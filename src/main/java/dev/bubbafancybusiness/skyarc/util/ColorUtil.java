package dev.bubbafancybusiness.skyarc.util;

import org.bukkit.ChatColor;

import java.util.ArrayList;
import java.util.List;

/**
 * Small helper to color strings and lists (translate & codes).
 */
public class ColorUtil {
    public static String color(String s) {
        if (s == null) return "";
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    public static List<String> colorList(List<String> in) {
        if (in == null) return List.of();
        List<String> out = new ArrayList<>();
        for (String s : in) out.add(color(s));
        return out;
    }
}