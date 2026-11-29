use strict;
use warnings;
use FindBin qw($Bin);
use File::Find qw(find);
use File::Basename qw(dirname);

my $root = dirname($Bin);
sub read_text {
    open my $file, '<:raw', "$root/$_[0]" or die "$_[0]: $!";
    local $/;
    return <$file>;
}
my $gradle = read_text('app/build.gradle.kts');
for my $key (qw(namespace applicationId)) {
    die "$key must be com.utako.app\n" unless $gradle =~ /\b$key\s*=\s*"com\.utako\.app"/;
}
my $manifest = read_text('app/src/main/AndroidManifest.xml');
die "Wrong app/widget label\n" unless (() = $manifest =~ /android:label="Utako"/g) == 2;
for my $values ('values', 'values-v31') {
    die "Missing startup theme\n" unless read_text("app/src/main/res/$values/themes.xml") =~ /Theme\.Utako\.Starting/;
}
for my $extension (qw(png ico icns)) {
    die "Missing desktop icon\n" unless -f "$root/desktop/packaging/utako.$extension";
}
my $ico = read_text('desktop/packaging/utako.ico');
die "Windows icon must have a valid ICO header\n" unless length($ico) >= 22 && substr($ico, 0, 6) eq pack('vvv', 0, 1, 1);
my ($width, $height, $colours, $reserved, $planes, $bits, $size, $offset) = unpack('CCCCvvVV', substr($ico, 6, 16));
die "Invalid Windows icon entry\n" unless $width == 0 && $height == 0 && $planes == 1 && $bits == 32 && $offset == 22 && $size == length($ico) - $offset;
my $png = substr($ico, $offset);
die "Windows icon must contain a 256x256 PNG\n" unless substr($png, 0, 8) eq "\x89PNG\r\n\x1a\n" && substr($png, 16, 8) eq pack('NN', 256, 256);
die "Missing Room schema\n" unless -f "$root/shared/schemas/com.utako.app.data.db.AppDatabase/9.json";
my $sources = 0;
find({ no_chdir => 1, wanted => sub {
    return unless -f $_ && /\.kt$/;
    my $path = $File::Find::name;
    open my $file, '<:raw', $path or die "$path: $!";
    my $text = do { local $/; <$file> };
    die "Old package in $path\n" if $text =~ /com\.spotifry/;
    if ($text =~ /^package (com\.utako\.[\w.]+)/m) {
        (my $package = $1) =~ s{\.}{/}g;
        die "Package/path mismatch: $path\n" unless index($path, "$package/") >= 0;
    }
    $sources++;
}}, map { "$root/$_/src" } qw(app shared desktop));
for my $path ('app/src/main/java/com/utako/app/data/Updates.kt', 'desktop/src/main/kotlin/com/utako/desktop/Updates.kt') {
    my $text = read_text($path);
    die "Wrong update repository: $path\n" unless $text =~ m{api\.github\.com/repos/nekotopup/UtaKo-V2/releases};
    die "Upstream installer URL: $path\n" if $text =~ m{github\.com/Alnyz/spotifry/releases};
}
print "Branding checks passed ($sources Kotlin files).\n";
