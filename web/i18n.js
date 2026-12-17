// ponytail: client-side UI translations; pre-render locale pages when translated SEO/no-JS content is needed.
(() => {
  const locales = ['id', 'en', 'ja'];
  const parts = location.pathname.split('/').filter(Boolean);
  const lang = locales.includes(parts[0]) ? parts.shift() : 'id';
  const home = `/${lang}/library/`;
  const library = `/${lang}/library/`;
  const music = `/${lang}/music/`;
  const account = `/${lang}/account/`;
  const base = `/${lang}/`;
  const translations = {
    'Bahasa': ['Language', '言語'],
    'Cover lagu': ['Song cover', '曲のジャケット'],
    'Utako beranda': ['Utako home', 'Utako ホーム'],
    'WEB PLAYER': ['WEB PLAYER', 'ウェブプレーヤー'],
    'Utako · Musik untuk harimu': ['Utako · Music for your day', 'Utako · 今日の音楽'],
    'Utako · Library musik': ['Utako · Music library', 'Utako · 音楽ライブラリ'],
    'Utako · Akun': ['Utako · Account', 'Utako · アカウント'],
    'Utako · Lagu kiriman': ['Utako · A song for you', 'Utako · あなたへ届いた曲'],
    'Download Utako': ['Download Utako', 'Utakoをダウンロード'],
    'Akun': ['Account', 'アカウント'],
    'Akun Utako': ['Utako account', 'Utakoアカウント'],
    'Beranda': ['Home', 'ホーム'],
    'Library': ['Library', 'ライブラリ'],
    'Navigasi utama': ['Main navigation', 'メインナビゲーション'],
    'Library musik': ['Music library', '音楽ライブラリ'],
    'Rak musik': ['Your music shelf', '音楽の棚'],
    'Hubungkan': ['Connect', '接続'],
    'HASIL PENCARIAN': ['SEARCH RESULTS', '検索結果'],
    'Hapus': ['Clear', 'クリア'],
    'Buka YouTube Music': ['Open YouTube Music', 'YouTube Musicを開く'],
    'Cari di YouTube Music': ['Search YouTube Music', 'YouTube Musicで検索'],
    'Mencari di YouTube Music…': ['Searching YouTube Music…', 'YouTube Musicを検索中…'],
    'Lagu tidak ditemukan. Coba kata lain.': ['No songs found. Try another word.', '曲が見つかりません。別の言葉で試してください。'],
    'Pencarian gagal. Coba lagi.': ['Search failed. Try again.', '検索に失敗しました。もう一度お試しください。'],
    'Putar di sini': ['Play here', 'ここで再生'],
    'Buka library musik': ['Open music library', '音楽ライブラリを開く'],
    'Hubungkan ↗': ['Connect ↗', '接続する ↗'],
    'Bagian library': ['Library sections', 'ライブラリの項目'],
    'Semua musik': ['All music', 'すべての音楽'],
    'Semua lagu': ['All songs', 'すべての曲'],
    'Rekomendasi': ['Recommendations', 'おすすめ'],
    'Riwayat': ['History', '履歴'],
    'Ringkasan library': ['Library summary', 'ライブラリの概要'],
    'Hubungkan akun': ['Connect account', 'アカウントを接続'],
    'Muat playlist & riwayat': ['Load playlists & history', 'プレイリストと履歴を読み込む'],
    'Library, di mana saja': ['Your library, anywhere', 'どこでも、あなたのライブラリ'],
    'LIBRARY MUSIK': ['MUSIC LIBRARY', '音楽ライブラリ'],
    'Semua musikmu': ['All your music', 'あなたのすべての音楽'],
    'Semua playlist dan lagu yang tersinkron dari aplikasi Utako, plus riwayat dan rekomendasi YouTube Music. Pilih satu lagu untuk diputar di bar bawah.': ['Every playlist and song synced from the Utako app, plus listening history and YouTube Music recommendations. Pick a song to play in the bar below.', 'Utakoアプリから同期したすべてのプレイリストと曲、再生履歴、YouTube Musicのおすすめ。下のバーで曲を選んで再生できます。'],
    'Playlist tersimpan': ['Saved playlists', '保存したプレイリスト'],
    'Lagu di rak': ['Songs on your shelf', '棚の曲'],
    'Belum ada lagu. Masuk untuk memuat playlist, atau putar lagu dulu.': ['No songs yet. Sign in to load your playlists, or play a song first.', 'まだ曲がありません。ログインしてプレイリストを読み込むか、まず曲を再生してください。'],
    'Masuk untuk melihat rak musikmu': ['Sign in to see your music shelf', '音楽の棚を見るにはログイン'],
    'AKUN UTAKO': ['UTAKO ACCOUNT', 'UTAKOアカウント'],
    'Akun & sinkronisasi': ['Account & sync', 'アカウントと同期'],
    'Masuk dengan Google untuk menyinkronkan playlist, riwayat, dan posisi terakhir dari aplikasi Utako. Login ini terpisah dari akun YouTube dan hanya menyimpan sesi di tab ini.': ['Sign in with Google to sync playlists, history and last position from the Utako app. This login is separate from your YouTube account and only keeps a session in this tab.', 'Googleでログインすると、Utakoアプリのプレイリスト、再生履歴、最後の再生位置を同期できます。このログインはYouTubeアカウントとは別で、このタブにのみセッションを保存します。'],
    'Masuk ke Utako': ['Sign in to Utako', 'Utakoにログイン'],
    'Utako hanya memakai akun ini untuk sinkronisasi library. Tidak ada unggahan ke YouTube dan tidak ada perubahan pada playlist YouTube.': ['Utako only uses this account to sync your library. Nothing is uploaded to YouTube and no YouTube playlist is changed.', 'Utakoはこのアカウントをライブラリの同期にのみ使用します。YouTubeへのアップロードやYouTubeプレイリストの変更は行いません。'],
    'Tersambung': ['Connected', '接続済み'],
    'Playlist, riwayat, dan posisi terakhir tersinkron lewat akun ini.': ['Playlists, history and last position sync through this account.', 'プレイリスト、再生履歴、最後の再生位置はこのアカウントで同期されます。'],
    'Coba lagi': ['Try again', 'もう一度'],
    'Buka library': ['Open library', 'ライブラリを開く'],
    'Buka library musik ↗': ['Open music library ↗', '音楽ライブラリを開く ↗'],
    'Tutup': ['Close', '閉じる'],
    'Muat ulang library': ['Reload library', 'ライブラリを再読み込み'],
    'Playlist': ['Playlists', 'プレイリスト'],
    'Terakhir diputar': ['Recently played', '最近再生した曲'],
    'KOLEKSI & FAVORIT': ['COLLECTIONS & FAVORITES', 'コレクションとお気に入り'],
    'Jejak musikmu': ['Your listening trail', 'あなたの音楽の足跡'],
    'Riwayat lokal browser': ['History in this browser', 'このブラウザーの履歴'],
    'Playlist dari aplikasi muncul setelah akun Utako tersambung.': ['Connect your Utako account to see playlists from the app.', 'Utakoアカウントを接続すると、アプリのプレイリストが表示されます。'],
    'LIBRARY, DI MANA SAJA': ['YOUR LIBRARY, ANYWHERE', 'どこでも、あなたのライブラリ'],
    'Musikmu punya tempat.': ['A home for your music.', 'あなたの音楽に、居場所を。'],
    'Masuk untuk melihat playlist dan riwayat yang disinkronkan dari Utako. Login ini terpisah dari akun YouTube.': ['Sign in to see playlists and listening synced from Utako. This login is separate from your YouTube account.', 'ログインすると、Utakoから同期したプレイリストと再生履歴を確認できます。YouTubeアカウントとは別のログインです。'],
    'Lanjutkan dengan Google': ['Continue with Google', 'Googleで続ける'],
    'Aktifkan JavaScript untuk menghubungkan akun.': ['Enable JavaScript to connect your account.', 'アカウントを接続するにはJavaScriptを有効にしてください。'],
    'Musik dari YouTube. Tidak berafiliasi dengan Spotify atau Google.': ['Music from YouTube. Not affiliated with Spotify or Google.', '音楽はYouTubeから提供されます。SpotifyやGoogleとの提携はありません。'],
    'Jelajahi musik': ['Explore music', '音楽を探す'],
    'Jelajahi musik ↗': ['Explore music ↗', '音楽を探す ↗'],
    'Semua': ['All', 'すべて'],
    'Musik': ['Music', '音楽'],
    'UTAKO · RUANG UNTUK SELERAMU': ['UTAKO · ROOM FOR YOUR TASTE', 'UTAKO · あなたの好みのための場所'],
    'Hari ini,': ['Today,', '今日の、'],
    'nadamu.': ['your sound.', 'あなたの音。'],
    'Singgah di lagu yang kamu suka.': ['Stay with a song you love.', '好きな曲に、ひと休み。'],
    'Atau beri ruang untuk suara baru.': ['Or make room for something new.', '新しい音にも、場所をあけよう。'],
    'LANJUTKAN': ['KEEP LISTENING', '続きを聴く'],
    'JELAJAHI': ['EXPLORE', '探す'],
    'Dari rak Utako': ['From the Utako shelf', 'Utakoの棚から'],
    'PILIHAN EDITORIAL · BUKAN REKOMENDASI PERSONAL': ['EDITORIAL PICKS · NOT PERSONAL RECOMMENDATIONS', '編集部の選曲 · 個人向けのおすすめではありません'],
    'Mulai dari sini': ['Start here', 'ここから聴こう'],
    'REKOMENDASI YOUTUBE MUSIC': ['YOUTUBE MUSIC RECOMMENDATIONS', 'YouTube Musicのおすすめ'],
    'Untukmu hari ini': ['For you today', '今日のあなたへ'],
    'Buka YouTube Music ↗': ['Open YouTube Music ↗', 'YouTube Musicを開く ↗'],
    'Memuat rekomendasi…': ['Loading recommendations…', 'おすすめを読み込み中…'],
    'Rekomendasi YouTube Music belum bisa dimuat.': ['YouTube Music recommendations could not load.', 'YouTube Musicのおすすめを読み込めませんでした。'],
    'Jelajahi YouTube Music ↗': ['Explore YouTube Music ↗', 'YouTube Musicで探す ↗'],
    'Temukan favorit baru': ['Find a new favorite', '新しいお気に入りを見つけよう'],
    'Jelajahi langsung di YouTube Music ↗': ['Explore on YouTube Music ↗', 'YouTube Musicで音楽を探す ↗'],
    'LANJUTKAN SUASANANYA': ['KEEP THE MOMENT GOING', 'この気分のまま、続きを'],
    'Di browser ini': ['In this browser', 'このブラウザーで'],
    'Putar lagu. Favorit yang baru kamu dengar akan muncul di sini.': ['Play a song. Your recent listening will appear here.', '曲を再生すると、最近聴いた音楽がここに表示されます。'],
    'DARI APLIKASI UTAKO': ['FROM THE UTAKO APP', 'UTAKOアプリから'],
    'Playlist kamu': ['Your playlists', 'あなたのプレイリスト'],
    'Muat ulang': ['Refresh', '再読み込み'],
    'Keluar': ['Sign out', 'ログアウト'],
    'Buka Utako': ['Open Utako', 'Utakoで開く'],
    'Riwayat tersinkron': ['Synced listening', '同期した再生履歴'],
    'Belum ada.': ['Nothing here yet.', 'まだありません。'],
    'Musik untuk telingamu, ruang untuk seleramu.': ['Music for your ears. Room for your taste.', '耳には音楽を。好みには自由を。'],
    'Mau dengar apa hari ini?': ['What would you like to hear?', '今日は何を聴きたい？'],
    'Cari lagu atau playlist di halaman ini': ['Search songs or playlists on this page', 'このページの曲やプレイリストを検索'],
    'Cari lagu di YouTube Music': ['Search songs on YouTube Music', 'YouTube Musicで曲を検索'],
    'Cari di YouTube': ['Search YouTube', 'YouTubeで検索'],
    'Tentang lagu kiriman': ['About this shared song', '共有された曲について'],
    'DARI SATU TELINGA KE TELINGA LAINNYA': ['FROM ONE LISTENER TO ANOTHER', 'ひとりのリスナーから、もうひとりへ'],
    'Sebuah lagu.': ['One song.', 'ひとつの曲。'],
    'Sebuah cerita.': ['One story.', 'ひとつの物語。'],
    'Seseorang membagikan suara yang mereka suka. Sekarang, giliranmu mendengarkan.': ['Someone shared a sound they love. Now it is your turn to listen.', '誰かが好きな音楽を共有しました。今度は、あなたが聴く番です。'],
    'Singgah di rak musik': ['Visit your music shelf', '音楽の棚へ'],
    'Playlist dan pilihan Utako': ['Playlists and Utako picks', 'プレイリストとUtakoの選曲'],
    'Dengar dengan caramu.': ['Listen your way.', '自分のスタイルで聴こう。'],
    'Putar langsung di browser, atau buka aplikasi Utako untuk melanjutkan bersama koleksimu.': ['Play in your browser, or open Utako to continue with your collection.', 'ブラウザーで再生するか、Utakoアプリでコレクションと一緒に聴き続けよう。'],
    'UTAKO · LAGU KIRIMAN': ['UTAKO · A SONG FOR YOU', 'UTAKO · あなたへ届いた曲'],
    'DIBAGIKAN UNTUKMU': ['SHARED WITH YOU', 'あなたに共有された曲'],
    'Lagu Utako': ['Utako song', 'Utakoの曲'],
    'Putar di sini, atau buka di aplikasi Utako.': ['Play here, or open the Utako app.', 'ここで再生するか、Utakoアプリで開いてください。'],
    '▶ Putar di sini': ['▶ Play here', '▶ ここで再生'],
    'MASIH ADA BANYAK SUARA': ['THERE IS MORE TO HEAR', 'まだ、たくさんの音楽がある'],
    'Temukan lagu berikutnya.': ['Find your next song.', '次に聴く曲を見つけよう。'],
    'Jelajahi pilihan musik, atau kembali ke playlist yang kamu suka.': ['Explore our music picks, or return to a playlist you love.', '選曲をチェックしたり、好きなプレイリストに戻ったりしよう。'],
    'Buka rak musik ↗': ['Open your music shelf ↗', '音楽の棚を開く ↗'],
    'Link lagu tidak valid': ['Invalid song link', '曲のリンクが無効です'],
    'Pakai link lagu Utako yang benar.': ['Use a valid Utako song link.', '有効なUtakoの曲リンクを使用してください。'],
    'Utako belum terpasang. Putar lagu di browser.': ['Utako is not installed. Play the song in your browser.', 'Utakoがインストールされていません。ブラウザーで曲を再生してください。'],
    'Informasi lagu belum tersedia. Musik tetap bisa diputar.': ['Song details are unavailable. You can still play the music.', '曲の情報はまだありませんが、音楽は再生できます。'],
    'Putar lagu di sini atau buka aplikasi Utako.': ['Play the song here or open Utako.', 'ここで曲を再生するか、Utakoアプリを開いてください。'],
    'Pilih lagu untuk diputar': ['Choose a song to play', '再生する曲を選んでください'],
    'Musik dari YouTube · Utako Web': ['Music from YouTube · Utako Web', 'YouTubeの音楽 · Utako Web'],
    'Lagu sebelumnya': ['Previous song', '前の曲'],
    'Putar atau jeda': ['Play or pause', '再生または一時停止'],
    'Lagu berikutnya': ['Next song', '次の曲'],
    'Volume': ['Volume', '音量'],
    'Volume musik': ['Music volume', '音楽の音量'],
    'YouTube player tidak bisa dimuat': ['The YouTube player could not load', 'YouTubeプレーヤーを読み込めませんでした'],
    'YouTube player tidak merespons': ['The YouTube player is not responding', 'YouTubeプレーヤーが応答しません'],
    'Lagu ini tidak bisa diputar di browser. Coba buka aplikasi Utako.': ['This song cannot play in your browser. Try the Utako app.', 'この曲はブラウザーで再生できません。Utakoアプリをお試しください。'],
    'Lagu tanpa judul': ['Untitled song', 'タイトルのない曲'],
    'Memuat…': ['Loading…', '読み込み中…'],
    'Putar semua': ['Play all', 'すべて再生'],
    'Lihat lagu': ['Show songs', '曲を表示'],
    'Belum ada playlist. Buat di aplikasi, lalu sinkronkan.': ['No playlists yet. Create one in the app, then sync it.', 'まだプレイリストがありません。アプリで作成して同期してください。'],
    'Sesi berakhir. Masuk lagi.': ['Your session expired. Sign in again.', 'セッションが切れました。もう一度ログインしてください。'],
    'Sesi masuk tidak valid atau kedaluwarsa. Coba lagi.': ['This sign-in session is invalid or expired. Try again.', 'ログインセッションが無効か期限切れです。もう一度お試しください。'],
    'Google tidak mengembalikan kode masuk. Coba lagi.': ['Google did not return a sign-in code. Try again.', 'Googleからログインコードが返されませんでした。もう一度お試しください。'],
    'Respons masuk tidak valid.': ['Invalid sign-in response.', 'ログインの応答が無効です。'],
    'Progres lagu': ['Song progress', '曲の進行状況'],
    'Utako · Playlist kiriman': ['Utako · A playlist for you', 'Utako · あなたへ届いたプレイリスト'],
    'Playlist kiriman': ['Shared playlist', '共有プレイリスト'],
    'Playlist Utako': ['Utako playlist', 'Utakoのプレイリスト'],
    'Playlist tidak valid atau kosong.': ['This playlist link is invalid or empty.', 'このプレイリストのリンクは無効か空です。'],
    'Putar playlist di sini atau buka aplikasi Utako.': ['Play the playlist here or open the Utako app.', 'ここでプレイリストを再生するか、Utakoアプリを開いてください。'],
    'Tentang playlist kiriman': ['About this shared playlist', '共有されたプレイリストについて'],
    'Banyak lagu.': ['Many songs.', 'たくさんの曲。'],
    'Satu suasana.': ['One mood.', 'ひとつの雰囲気。'],
    'Seseorang membagikan playlist yang mereka buat. Putar berurutan di browser, atau buka di aplikasi Utako.': ['Someone shared a playlist they made. Play it in order in your browser, or open it in the Utako app.', '誰かが作ったプレイリストが共有されました。ブラウザーで順番に再生するか、Utakoアプリで開いてください。'],
    'Putar tanpa aplikasi.': ['Play without the app.', 'アプリなしで再生。'],
    'Tekan Putar semua untuk mendengar di browser lewat bar bawah. Buka Utako untuk menyimpannya ke rak.': ['Press Play all to listen in your browser from the bar below. Open Utako to save it to your shelf.', '「すべて再生」を押すと下のバーでブラウザー再生できます。Utakoで開くと棚に保存できます。'],
    'Playlist dan riwayatmu': ['Playlists and history', 'プレイリストと履歴'],
    'Pilihan Utako': ['Utako picks', 'Utakoの選曲'],
    'UTAKO · PLAYLIST KIRIMAN': ['UTAKO · A PLAYLIST FOR YOU', 'UTAKO · あなたへ届いたプレイリスト'],
    'URUTAN LAGU': ['TRACK ORDER', '曲順'],
    'Isi playlist': ['Playlist tracks', 'プレイリストの曲'],
    'Playlist dan pilihan Utako': ['Playlists and Utako picks', 'プレイリストとUtakoの選曲'],
  };
  const t = source => lang === 'id' ? String(source) : translations[source]?.[lang === 'en' ? 0 : 1] ?? String(source);
  const songCount = count => `${new Intl.NumberFormat(lang).format(count)}${lang === 'ja' ? '曲' : lang === 'en' ? count === 1 ? ' song' : ' songs' : ' lagu'}`;
  const playlistCount = count => `${new Intl.NumberFormat(lang).format(count)}${lang === 'ja' ? 'プレイリスト' : lang === 'en' ? count === 1 ? ' playlist' : ' playlists' : ' playlist'}`;
  const href = path => path === '/' ? home + (path.match(/[?#].*$/)?.[0] || '')
    : /^\/library\/?(?:[?#].*)?$/.test(path) ? library + (path.match(/[?#].*$/)?.[0] || '')
    : /^\/music\/?(?:[?#].*)?$/.test(path) ? music + (path.match(/[?#].*$/)?.[0] || '')
    : /^\/account\/?(?:[?#].*)?$/.test(path) ? account + (path.match(/[?#].*$/)?.[0] || '')
    : /^\/[A-Za-z0-9_-]{11}\/?$/.test(path) ? `${base}${path.split('/')[1]}/` : path;
  function apply(root = document.body) {
    const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
    while (walker.nextNode()) {
      const node = walker.currentNode;
      if (node.parentElement?.closest('script, style, [data-no-i18n], .music-card.song strong')) continue;
      const source = node.nodeValue.trim();
      if (source && translations[source]) node.nodeValue = node.nodeValue.replace(source, t(source));
    }
    root.querySelectorAll('[aria-label], [title], [placeholder], [alt]').forEach(element => {
      for (const attribute of ['aria-label', 'title', 'placeholder', 'alt']) if (element.hasAttribute(attribute)) element.setAttribute(attribute, t(element.getAttribute(attribute)));
    });
    root.querySelectorAll('a[href^="/"]').forEach(anchor => anchor.setAttribute('href', href(anchor.getAttribute('href'))));
  }
  window.UtakoI18n = { lang, home, library, music, account, route: parts, t, songCount, playlistCount, href, apply };
  document.documentElement.lang = lang;
  document.addEventListener('DOMContentLoaded', () => {
    apply(); document.title = t(document.title);
    const select = document.querySelector('#language');
    if (!select) return;
    select.value = lang;
    select.addEventListener('change', () => {
      if (!locales.includes(select.value)) return;
      const url = new URL(location.href);
      const route = parts.length ? parts.join('/') + '/' : '';
      url.pathname = `/${select.value}/${route}`;
      location.assign(url.href);
    });
  });
})();
