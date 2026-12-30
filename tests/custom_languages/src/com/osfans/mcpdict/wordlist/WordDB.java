package com.osfans.mcpdict.wordlist;

import java.util.*;

public class WordDB {
    public static List<Map<String,String>> languageRows() {
        return List.of(Map.of("語言","普通話","簡稱","普","地點",""),
                Map.of("語言","連城培田話","簡稱","連城培田","地點","福建/龍巖/連城/宣和/培田"),
                Map.of("語言","乙村話","簡稱","同名村","地點","乙地"),
                Map.of("語言","靈寶故縣話","簡稱","靈寶故縣","地點","靈寶"));
    }
    public static boolean historical(Map<String,String> row) { return false; }
    public static String getLabelByLanguage(String language) { return language; }
    public static int getColor(String label) { return 0xff556677; }
}
