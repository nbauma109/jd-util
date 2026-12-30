package jd.core.preferences;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public class PreferencesTest {

    private Preferences preferences;

    @Before
    public void setUp() {
        preferences = new Preferences();
    }

    @Test
    public void testDefaultConstructor() {
        Assert.assertFalse(preferences.getShowDefaultConstructor());
        Assert.assertTrue(preferences.getRealignmentLineNumber());
        Assert.assertTrue(preferences.isShowPrefixThis());
        Assert.assertFalse(preferences.isUnicodeEscape());
        Assert.assertTrue(preferences.isShowLineNumbers());
        Assert.assertTrue(preferences.isWriteMetaData());
    }

    @Test
    public void testConstructorWithPreferencesMap() {
        Map<String, String> preferencesMap = new HashMap<>();
        preferencesMap.put(Preferences.ESCAPE_UNICODE_CHARACTERS, "true");
        preferencesMap.put(Preferences.OMIT_THIS_PREFIX, "false");
        preferencesMap.put(Preferences.DISPLAY_DEFAULT_CONSTRUCTOR, "true");
        preferencesMap.put(Preferences.REALIGN_LINE_NUMBERS, "false");
        preferencesMap.put(Preferences.WRITE_LINE_NUMBERS, "false");
        preferencesMap.put(Preferences.WRITE_METADATA, "false");

        Preferences configuredPreferences = new Preferences(preferencesMap);

        Assert.assertTrue(configuredPreferences.isUnicodeEscape());
        Assert.assertTrue(configuredPreferences.isShowPrefixThis());
        Assert.assertTrue(configuredPreferences.getShowDefaultConstructor());
        Assert.assertFalse(configuredPreferences.getRealignmentLineNumber());
        Assert.assertFalse(configuredPreferences.isShowLineNumbers());
        Assert.assertFalse(configuredPreferences.isWriteMetaData());
    }

    @Test
    public void testConstructorWithEmptyPreferencesMap() {
        Preferences configuredPreferences = new Preferences(Collections.emptyMap());

        Assert.assertFalse(configuredPreferences.isUnicodeEscape());
        Assert.assertTrue(configuredPreferences.isShowPrefixThis());
        Assert.assertFalse(configuredPreferences.getShowDefaultConstructor());
        Assert.assertFalse(configuredPreferences.getRealignmentLineNumber());
        Assert.assertTrue(configuredPreferences.isShowLineNumbers());
        Assert.assertTrue(configuredPreferences.isWriteMetaData());
    }

    @Test
    public void testConstructorWithPartialPreferencesMap() {
        Preferences withoutLineNumbers = new Preferences(Map.of(Preferences.WRITE_LINE_NUMBERS, "false"));
        Assert.assertFalse(withoutLineNumbers.isShowLineNumbers());
        Assert.assertTrue(withoutLineNumbers.isWriteMetaData());

        Preferences withoutMetadata = new Preferences(Map.of(Preferences.WRITE_METADATA, "false"));
        Assert.assertTrue(withoutMetadata.isShowLineNumbers());
        Assert.assertFalse(withoutMetadata.isWriteMetaData());
    }

    @Test
    public void testSetShowDefaultConstructor() {
        preferences.setShowDefaultConstructor(true);
        Assert.assertTrue(preferences.getShowDefaultConstructor());

        preferences.setShowDefaultConstructor(false);
        Assert.assertFalse(preferences.getShowDefaultConstructor());
    }

    @Test
    public void testSetRealignmentLineNumber() {
        preferences.setRealignmentLineNumber(true);
        Assert.assertTrue(preferences.getRealignmentLineNumber());

        preferences.setRealignmentLineNumber(false);
        Assert.assertFalse(preferences.getRealignmentLineNumber());
    }

    @Test
    public void testSetShowPrefixThis() {
        preferences.setShowPrefixThis(true);
        Assert.assertTrue(preferences.isShowPrefixThis());

        preferences.setShowPrefixThis(false);
        Assert.assertFalse(preferences.isShowPrefixThis());
    }

    @Test
    public void testSetUnicodeEscape() {
        preferences.setUnicodeEscape(true);
        Assert.assertTrue(preferences.isUnicodeEscape());

        preferences.setUnicodeEscape(false);
        Assert.assertFalse(preferences.isUnicodeEscape());
    }

    @Test
    public void testSetShowLineNumbers() {
        preferences.setShowLineNumbers(true);
        Assert.assertTrue(preferences.isShowLineNumbers());

        preferences.setShowLineNumbers(false);
        Assert.assertFalse(preferences.isShowLineNumbers());
    }

    @Test
    public void testSetWriteMetaData() {
        preferences.setWriteMetaData(true);
        Assert.assertTrue(preferences.isWriteMetaData());

        preferences.setWriteMetaData(false);
        Assert.assertFalse(preferences.isWriteMetaData());
    }
}
