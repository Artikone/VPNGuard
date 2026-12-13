package com.vpnguard.app;
import java.util.*;
final class Policy {
    static Set<String> exceptions(Map<String,Integer> installed, Set<String> selected, String vpn) {
        Set<Integer> protectedUids = new HashSet<>();
        for (String p : selected) {
            Integer uid = installed.get(p);
            if (uid == null || uid % 100000 < 10000) throw new IllegalArgumentException("Недоступный UID: " + p);
            protectedUids.add(uid);
        }
        if (selected.isEmpty() || !installed.containsKey(vpn) || protectedUids.contains(installed.get(vpn)))
            throw new IllegalArgumentException("Выберите приложения, не включая VPN-клиент или приложения с его UID.");
        Set<String> result = new HashSet<>();
        for (Map.Entry<String,Integer> e : installed.entrySet())
            if (e.getValue() % 100000 >= 10000 && !protectedUids.contains(e.getValue()) && !e.getKey().equals(vpn)) result.add(e.getKey());
        return result;
    }
}
