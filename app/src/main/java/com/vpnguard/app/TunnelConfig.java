package com.vpnguard.app;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.amnezia.awg.config.Config;
import org.amnezia.awg.config.InetNetwork;
import org.amnezia.awg.config.Peer;
import java.util.*;

final class TunnelConfig {
    static Config parse(byte[] raw)throws Exception {
        Config c=Config.parse(new BufferedReader(new InputStreamReader(new ByteArrayInputStream(raw),StandardCharsets.UTF_8)));
        if(c.getPeers().size()!=1)throw new IllegalArgumentException("Нужен один Peer");
        Peer peer=c.getPeers().get(0);
        if(peer.getEndpoint().isEmpty())throw new IllegalArgumentException("Нет адреса VPN-сервера");
        boolean v4=false,v6=false,a4=false,a6=false;
        for(InetNetwork n:peer.getAllowedIps()){if(n.getMask()==0){if(n.getAddress() instanceof Inet4Address)v4=true;else v6=true;}}
        for(InetNetwork n:c.getInterface().getAddresses()){if(n.getAddress() instanceof Inet4Address)a4=true;else a6=true;}
        if(!v4||!a4)throw new IllegalArgumentException("Нужны IPv4 Address и AllowedIPs = 0.0.0.0/0");
        if(v6&&!a6)throw new IllegalArgumentException("Для IPv6 нужен адрес интерфейса IPv6");
        if(c.getInterface().getDnsServers().isEmpty())throw new IllegalArgumentException("В конфигурации нужен DNS");
        for(InetAddress dns:c.getInterface().getDnsServers())if(dns instanceof Inet6Address&&!v6)throw new IllegalArgumentException("IPv6 DNS без IPv6 маршрута");
        if(!c.getInterface().getPreUp().isEmpty()||!c.getInterface().getPostUp().isEmpty()||!c.getInterface().getPreDown().isEmpty()||!c.getInterface().getPostDown().isEmpty())throw new IllegalArgumentException("Скрипты не поддерживаются");
        return c;
    }
}
