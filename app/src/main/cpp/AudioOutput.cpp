#include <jni.h>
#include <sys/ioctl.h>
#include <linux/usbdevice_fs.h>
#include <oboe/Oboe.h>
#include <oboe/FifoBuffer.h>
#include <algorithm>
#include <array>
#include <atomic>
#include <cerrno>
#include <cmath>
#include <memory>
#include <vector>

namespace {
// Media3 produces whole PCM frames. Only the Oboe callback runs on a second thread.
struct Pcm final : oboe::AudioStreamDataCallback, oboe::AudioStreamErrorCallback {
    const int channels;
    oboe::FifoBuffer fifo;
    std::atomic<float> gain{0};
    std::atomic<int64_t> played{0};
    std::atomic<bool> failed{false};

    Pcm(int rate, int channels) : channels(channels), fifo(channels * 2, rate / 10) {}

    int render(int16_t *samples, int frames) {
        const int count = fifo.read(samples, frames);
        const float volume = gain.load();
        if (volume != 1) {
            for (int i = 0; i < count * channels; ++i) samples[i] = int16_t(samples[i] * volume);
        }
        std::fill(samples + count * channels, samples + frames * channels, 0);
        return count;
    }

    oboe::DataCallbackResult onAudioReady(oboe::AudioStream *, void *data, int32_t frames) override {
        played = fifo.getReadCounter();
        render(static_cast<int16_t *>(data), frames);
        return oboe::DataCallbackResult::Continue;
    }

    bool onError(oboe::AudioStream *, oboe::Result) override {
        failed = true;
        return true; // The playback thread owns stop and close, including on disconnect.
    }
};

// A request and its storage must keep the same addresses until REAPURB or connection close.
struct Transfer {
    alignas(usbdevfs_urb) unsigned char header[sizeof(usbdevfs_urb) + 32 * sizeof(usbdevfs_iso_packet_desc)]{};
    usbdevfs_urb *urb = reinterpret_cast<usbdevfs_urb *>(header);
    std::vector<int16_t> data;
    int frames = 0;
    bool pending = false;

    void init(int endpoint, int packets, int maxBytes) {
        data.resize((packets * maxBytes + 1) / 2);
        urb->type = USBDEVFS_URB_TYPE_ISO;
        urb->endpoint = endpoint;
        urb->flags = USBDEVFS_URB_ISO_ASAP;
        urb->number_of_packets = packets;
        urb->buffer = data.data();
        urb->usercontext = this;
    }

    bool submit(int fd) {
        urb->status = urb->error_count = urb->actual_length = 0;
        pending = ioctl(fd, USBDEVFS_SUBMITURB, urb) == 0;
        return pending;
    }
};

struct Usb {
    const int fd, rate, packetsPerSecond, maxBytes;
    std::array<Transfer, 8> transfers; // Up to 32 ms queued across Media3 render calls.
    Transfer feedback;
    int64_t phase = 0, rateQ16;

    Usb(int fd, int rate, int packetsPerSecond, int endpoint, int maxBytes, int feedbackEndpoint, int feedbackBytes)
        : fd(fd), rate(rate), packetsPerSecond(packetsPerSecond), maxBytes(maxBytes), rateQ16(int64_t(rate) << 16) {
        for (auto &t : transfers) t.init(endpoint, packetsPerSecond / 250, maxBytes);
        if (feedbackEndpoint) {
            feedback.init(feedbackEndpoint, 1, feedbackBytes);
            feedback.urb->buffer_length = feedback.urb->iso_frame_desc[0].length = feedbackBytes;
        }
    }

    void cancel() {
        for (auto &t : transfers) if (t.pending) ioctl(fd, USBDEVFS_DISCARDURB, t.urb);
        if (feedback.pending) ioctl(fd, USBDEVFS_DISCARDURB, feedback.urb);
    }

    bool pump(Pcm &pcm, bool playing, bool draining) {
        for (;;) {
            usbdevfs_urb *done = nullptr;
            if (ioctl(fd, USBDEVFS_REAPURBNDELAY, &done) < 0) {
                if (errno == EINTR) continue;
                if (errno == EAGAIN) break;
                return false;
            }
            auto *t = static_cast<Transfer *>(done->usercontext);
            t->pending = false;
            if (done->status || done->error_count) return false;
            for (int i = 0; i < done->number_of_packets; ++i) {
                if (done->iso_frame_desc[i].status) return false;
            }
            if (t == &feedback) {
                // Full speed feedback is 10.14 samples/ms, high speed is 16.16 samples/microframe.
                const auto n = done->iso_frame_desc[0].actual_length;
                auto *p = static_cast<uint8_t *>(done->buffer);
                if (n == 3 || n == 4) {
                    int64_t value = p[0] | (p[1] << 8) | (p[2] << 16);
                    if (n == 4) value |= int64_t(p[3]) << 24;
                    value *= n == 3 ? 4000 : 8000;
                    if (std::abs(value - (int64_t(rate) << 16)) < int64_t(rate) * 655) rateQ16 = value;
                }
            } else {
                pcm.played += t->frames;
            }
        }
        if (!playing) return true;
        if (feedback.urb->endpoint && !feedback.pending && !feedback.submit(fd)) return false;
        const int64_t divisor = int64_t(packetsPerSecond) << 16;
        for (auto &t : transfers) {
            if (t.pending) continue;
            const int available = pcm.fifo.getFullFramesAvailable();
            int64_t next = phase;
            int frames = 0;
            for (int i = 0; i < t.urb->number_of_packets; ++i) {
                next += rateQ16;
                const int count = next / divisor;
                next %= divisor;
                const int bytes = count * pcm.channels * 2;
                if (bytes > maxBytes) return false;
                t.urb->iso_frame_desc[i].length = bytes;
                frames += count;
            }
            if (!available || (!draining && available < frames)) break;
            phase = next;
            t.frames = pcm.render(t.data.data(), frames);
            t.urb->buffer_length = frames * pcm.channels * 2;
            if (!t.submit(fd)) return false;
        }
        return true;
    }
};

struct Output {
    std::shared_ptr<Pcm> pcm;
    std::shared_ptr<oboe::AudioStream> stream;
    std::unique_ptr<Usb> usb;
    bool playing = false, draining = false;

    void update() {
        if (usb && !pcm->failed && !usb->pump(*pcm, playing, draining)) pcm->failed = true;
    }

    ~Output() {
        if (stream) {
            if (playing) stream->requestStop();
            stream->close();
        }
        if (usb) usb->cancel();
    }
};
} // namespace

#define JNI_METHOD(name) Java_com_utako_app_player_NativeAudio_##name

extern "C" JNIEXPORT jint JNICALL JNI_METHOD(usbSpeed)(JNIEnv *, jobject, jint fd) {
    return ioctl(fd, USBDEVFS_GET_SPEED, 0);
}

extern "C" JNIEXPORT jlong JNICALL JNI_METHOD(open)(JNIEnv *, jobject, jint rate, jint channels, jint fd,
        jint endpoint, jint maxBytes, jint packetsPerSecond, jint feedback, jint feedbackBytes) {
    if (rate < 8000 || rate > 384000 || channels < 1 || channels > 2) return 0;
    auto output = std::make_unique<Output>();
    output->pcm = std::make_shared<Pcm>(rate, channels);
    if (fd >= 0) {
        if (endpoint < 1 || endpoint > 15 || maxBytes < 1 || maxBytes > 1024 ||
            (feedback && (feedback < 129 || feedback > 143 || feedbackBytes < 3 || feedbackBytes > 4)) ||
            (packetsPerSecond != 1000 && packetsPerSecond != 2000 &&
             packetsPerSecond != 4000 && packetsPerSecond != 8000)) return 0;
        output->usb = std::make_unique<Usb>(fd, rate, packetsPerSecond, endpoint, maxBytes, feedback, feedbackBytes);
    } else {
        oboe::AudioStreamBuilder builder;
        const auto result = builder.setDirection(oboe::Direction::Output)
            ->setAudioApi(oboe::AudioApi::AAudio)
            ->setUsage(oboe::Usage::Media)->setContentType(oboe::ContentType::Music)
            ->setSharingMode(oboe::SharingMode::Exclusive)
            ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
            ->setSampleRate(rate)->setChannelCount(channels)->setFormat(oboe::AudioFormat::I16)
            ->setDataCallback(output->pcm)->setErrorCallback(output->pcm)->openStream(output->stream);
        if (result != oboe::Result::OK) return 0;
        const auto &s = output->stream;
        if (s->getSharingMode() != oboe::SharingMode::Exclusive || s->getSampleRate() != rate ||
            s->getChannelCount() != channels || s->getFormat() != oboe::AudioFormat::I16) return 0;
    }
    return reinterpret_cast<jlong>(output.release());
}

extern "C" JNIEXPORT void JNICALL JNI_METHOD(play)(JNIEnv *, jobject, jlong handle, jboolean playing) {
    auto &out = *reinterpret_cast<Output *>(handle);
    if (out.playing == bool(playing)) return;
    out.playing = playing;
    if (out.stream) {
        auto result = playing ? out.stream->requestStart() : out.stream->pause(100000000);
        if (result != oboe::Result::OK) out.pcm->failed = true;
    }
    out.update();
}

extern "C" JNIEXPORT jint JNICALL JNI_METHOD(write)(JNIEnv *env, jobject, jlong handle, jobject buffer,
        jint offset, jint bytes) {
    auto &out = *reinterpret_cast<Output *>(handle);
    auto *data = static_cast<uint8_t *>(env->GetDirectBufferAddress(buffer));
    const int stride = out.pcm->channels * 2;
    if (!data || offset < 0 || bytes < 0 || bytes % stride ||
        jlong(offset) + bytes > env->GetDirectBufferCapacity(buffer) || out.pcm->failed) return -1;
    const int frames = out.pcm->fifo.write(data + offset, bytes / stride);
    out.update();
    return out.pcm->failed ? -1 : frames * stride;
}

extern "C" JNIEXPORT jlong JNICALL JNI_METHOD(position)(JNIEnv *, jobject, jlong handle, jboolean drain) {
    auto &out = *reinterpret_cast<Output *>(handle);
    out.draining = drain;
    out.update();
    return out.pcm->failed ? -1 : out.pcm->played.load();
}

extern "C" JNIEXPORT void JNICALL JNI_METHOD(volume)(JNIEnv *, jobject, jlong handle, jfloat gain) {
    reinterpret_cast<Output *>(handle)->pcm->gain = std::isfinite(gain) ? std::clamp(gain, 0.f, 1.f) : 0.f;
}

extern "C" JNIEXPORT void JNICALL JNI_METHOD(close)(JNIEnv *, jobject, jlong handle) {
    delete reinterpret_cast<Output *>(handle);
}
