package com.vpnguard.app;
import java.util.*;
public class PolicyTest {
 public static void main(String[] args) {
  Map<String,Integer> apps=Map.of("vpn",10001,"protected",10002,"shared",10002,"normal",10003,"system",1000);
  if(!Policy.exceptions(apps,Set.of("protected"),"vpn").equals(Set.of("normal"))) throw new AssertionError("shared UID");
  for(Set<String> invalid:List.of(Set.of("vpn"),Set.of("system"),Set.of("missing"),Collections.<String>emptySet())) {
   try { Policy.exceptions(apps,invalid,"vpn"); throw new AssertionError("accepted invalid selection"); } catch(IllegalArgumentException expected) {}
  }
  System.out.println("PASS: shared UID, VPN exclusion, invalid selections");
 }
}