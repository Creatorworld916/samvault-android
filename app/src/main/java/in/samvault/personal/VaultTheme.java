package in.samvault.personal;

enum VaultTheme {
    AURORA("Aurora", 0xff0a1718, 0xff132829, 0xff294445, 0xffeffdf6, 0xffacc9c2,
            0xff82f2c2, 0xff43caa7, 0xff123d3a, 0xff174f48, 0xffffbcaa),
    DUSK("Dusk", 0xff191426, 0xff2a2139, 0xff503b60, 0xfffef5ff, 0xffcbb9d6,
            0xffe8b5ff, 0xffc994eb, 0xff412855, 0xff543572, 0xffffc2c5),
    EMBER("Ember", 0xff1c1511, 0xff2c211c, 0xff513a2e, 0xfffff5e9, 0xffdec1af,
            0xffffce82, 0xffeda059, 0xff4b3022, 0xff694328, 0xffffc5be);

    final String title;
    final int background;
    final int surface;
    final int outline;
    final int text;
    final int muted;
    final int accent;
    final int accentEnd;
    final int heroStart;
    final int heroEnd;
    final int error;

    VaultTheme(String title, int background, int surface, int outline, int text, int muted,
            int accent, int accentEnd, int heroStart, int heroEnd, int error) {
        this.title = title;
        this.background = background;
        this.surface = surface;
        this.outline = outline;
        this.text = text;
        this.muted = muted;
        this.accent = accent;
        this.accentEnd = accentEnd;
        this.heroStart = heroStart;
        this.heroEnd = heroEnd;
        this.error = error;
    }

    static VaultTheme fromName(String name) {
        for (VaultTheme theme : values()) {
            if (theme.name().equals(name)) return theme;
        }
        return AURORA;
    }
}
