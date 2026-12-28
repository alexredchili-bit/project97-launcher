package zombie.plz.access;

public interface PLZTexturePackAccess {
    String plzFileName();

    /** Width in the high 32 bits, height in the low 32, or 0 when the page is unknown. */
    long plzPageSize(String pageName);
}
