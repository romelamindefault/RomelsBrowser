package me.champdev.weblock;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class FavoritesTest {

    @Test
    public void resolvesDomainsIpsAndSearchQueriesCorrectly() {
        assertEquals("https://youtube.com", Favorites.resolveInput("youtube.com", false));
        assertEquals("https://www.youtube.com/watch?v=123", Favorites.resolveInput("https://www.youtube.com/watch?v=123", false));
        assertEquals("http://192.168.1.50:8080/ui", Favorites.resolveInput("192.168.1.50:8080/ui", false));
        assertEquals("http://localhost:3000", Favorites.resolveInput("localhost:3000", false));
        assertEquals("https://duckduckgo.com/?q=4k+movies", Favorites.resolveInput("4k movies", false));
        assertEquals("https://www.google.com/search?q=4k+movies", Favorites.resolveInput("4k movies", true));
    }

    @Test
    public void normalizesFavoriteUrlsAndExtractsHostLabels() {
        assertEquals("https://youtube.com", Favorites.normalizeFavoriteUrl("youtube.com/"));
        assertEquals("youtube.com", Favorites.hostLabel("https://www.youtube.com/watch?v=1"));
    }
}
