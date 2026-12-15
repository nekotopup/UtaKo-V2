// mpv writes a WAVE stream to a local pipe. The WDM-KS callback clocks delivery to the DAC.
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <portaudio.h>

static HANDLE pipeIn, finished;
static unsigned char partial[8];
static DWORD remainder;
static LONG sourceEnded;

// PortAudio's WDM-KS backend only accepts callback streams. This pipe end is nonblocking.
static int render(const void *input, void *output, unsigned long frames,
                  const PaStreamCallbackTimeInfo *time, PaStreamCallbackFlags flags, void *user) {
    unsigned char *data = output;
    DWORD used = remainder, size = frames * 8;
    memcpy(data, partial, used);
    int result = paContinue;
    while (used < size) {
        DWORD n;
        if (!ReadFile(pipeIn, data + used, size - used, &n, NULL)) {
            DWORD error = GetLastError();
            if (error == ERROR_BROKEN_PIPE && used % 8 == 0) {
                InterlockedExchange(&sourceEnded, 1);
                result = paComplete;
            } else if (error != ERROR_NO_DATA) result = paAbort;
            break;
        }
        if (!n) break;
        used += n;
    }
    remainder = used % 8;
    used -= remainder;
    memcpy(partial, data + used, remainder);
    memset(data + used, 0, size - used);
    return result;
}

static void onFinished(void *user) { SetEvent(finished); }

static int play(PaDeviceIndex device) {
    unsigned char header[68];
    for (DWORD offset = 0; offset < sizeof header;) {
        DWORD n;
        if (!ReadFile(pipeIn, header + offset, sizeof header - offset, &n, NULL) || !n) {
            fprintf(stderr, "Incomplete WAVE header (%lu)\n", GetLastError());
            return 0;
        }
        offset += n;
    }
    uint32_t rate;
    memcpy(&rate, header + 24, sizeof rate);
    // mpv's WAVEFORMATEXTENSIBLE, 32-bit float stereo. Refuse a different layout before playing.
    if (memcmp(header, "RIFF", 4) || memcmp(header + 8, "WAVEfmt ", 8) ||
        memcmp(header + 16, "\x28\0\0\0\xfe\xff\x02\0", 8) || memcmp(header + 32, "\x08\0\x20\0", 4) ||
        memcmp(header + 44, "\x03\0\0\0\0\0\x10\0\x80\0\0\xaa\0\x38\x9b\x71", 16) ||
        memcmp(header + 60, "data", 4) || rate < 8000 || rate > 384000) {
        fprintf(stderr, "Unsupported audio format\n");
        return 0;
    }
    DWORD mode = PIPE_READMODE_BYTE | PIPE_NOWAIT;
    if (!SetNamedPipeHandleState(pipeIn, &mode, NULL, NULL)) {
        fprintf(stderr, "Cannot set pipe mode (%lu)\n", GetLastError());
        return 0;
    }
    remainder = 0;
    sourceEnded = 0;
    ResetEvent(finished);
    PaStreamParameters params = {device, 2, paFloat32, Pa_GetDeviceInfo(device)->defaultLowOutputLatency, NULL};
    PaStream *stream = NULL;
    PaError error = Pa_OpenStream(&stream, NULL, &params, rate, paFramesPerBufferUnspecified,
                                  paDitherOff, render, NULL);
    if (!error) error = Pa_SetStreamFinishedCallback(stream, onFinished);
    if (!error) error = Pa_StartStream(stream);
    if (!error) {
        printf("active %lu\n", (unsigned long)rate);
        while (WaitForSingleObject(finished, 250) == WAIT_TIMEOUT && Pa_IsStreamActive(stream) == 1) {}
        // Only a closed writer ends a track. Some drivers stop without reporting an error.
        error = Pa_StopStream(stream);
        if (!error && !sourceEnded) error = paDeviceUnavailable;
        if (!error) puts("idle");
    }
    if (stream) Pa_CloseStream(stream);
    if (error) fprintf(stderr, "%s\n", Pa_GetErrorText(error));
    return !error;
}

static HANDLE createPipe(const wchar_t *name, DWORD flags) {
    return CreateNamedPipeW(name, PIPE_ACCESS_DUPLEX | flags, PIPE_TYPE_BYTE | PIPE_REJECT_REMOTE_CLIENTS,
                            2, 0, 16384, 0, NULL);
}

// Closing the parent process also closes its stdin writer, even if no track has started.
static DWORD WINAPI watchParent(void *unused) {
    while (getchar() != EOF) {}
    ExitProcess(0);
}

int wmain(int argc, wchar_t **argv) {
    setvbuf(stdout, NULL, _IONBF, 0);
    if (argc != 1 && argc != 3) return 1;
    if (Pa_Initialize() != paNoError) return 1;
    char name[1024];
    if (argc == 3 && !WideCharToMultiByte(CP_UTF8, 0, argv[2], -1, name, sizeof name, NULL, NULL)) return 1;
    PaDeviceIndex device = paNoDevice;
    for (int i = 0; i < Pa_GetDeviceCount(); i++) {
        const PaDeviceInfo *info = Pa_GetDeviceInfo(i);
        if (!info || info->maxOutputChannels < 2 || Pa_GetHostApiInfo(info->hostApi)->type != paWDMKS ||
            strpbrk(info->name, "\r\n")) continue;
        if (argc == 1) puts(info->name);
        else if (strcmp(name, info->name) == 0) {
            if (device != paNoDevice) return 1;
            device = i;
        }
    }
    if (argc == 1) { Pa_Terminate(); return 0; }
    if (device == paNoDevice) return 1;
    finished = CreateEventW(NULL, TRUE, FALSE, NULL);
    if (!finished || !CreateThread(NULL, 0, watchParent, NULL, 0, NULL)) return 1;
    pipeIn = createPipe(argv[1], FILE_FLAG_FIRST_PIPE_INSTANCE);
    if (pipeIn == INVALID_HANDLE_VALUE) return 1;
    puts("ready");
    for (;;) {
        if (!ConnectNamedPipe(pipeIn, NULL) && GetLastError() != ERROR_PIPE_CONNECTED) return 1;
        HANDLE next = createPipe(argv[1], 0);
        if (next == INVALID_HANDLE_VALUE) return 1;
        if (!play(device)) puts("error");
        DisconnectNamedPipe(pipeIn);
        CloseHandle(pipeIn);
        pipeIn = next;
    }
}
