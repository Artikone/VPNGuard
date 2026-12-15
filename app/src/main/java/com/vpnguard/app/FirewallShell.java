package com.vpnguard.app;

import android.os.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/** Privileged Shizuku user service. Only the fixed connectivity commands are exposed. */
public final class FirewallShell extends Binder {
    static final String DESCRIPTOR="com.vpnguard.app.FirewallShell";
    public FirewallShell(){attachInterface(null,DESCRIPTOR);}
    @Override protected boolean onTransact(int code,Parcel data,Parcel reply,int flags)throws RemoteException{
        if(code==INTERFACE_TRANSACTION){reply.writeString(DESCRIPTOR);return true;}
        if(code!=FIRST_CALL_TRANSACTION)return super.onTransact(code,data,reply,flags);
        data.enforceInterface(DESCRIPTOR);
        String action=data.readString(), pkg=data.readString();
        try {
            String[] args;
            if("chain".equals(action))args=new String[]{"get-chain3-enabled"};
            else if("chain-on".equals(action)||"chain-off".equals(action))args=new String[]{"set-chain3-enabled",String.valueOf("chain-on".equals(action))};
            else {
                if(pkg==null||!pkg.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))throw new IllegalArgumentException("Invalid package");
                if("get".equals(action))args=new String[]{"get-package-networking-enabled",pkg};
                else if("block".equals(action)||"allow".equals(action))args=new String[]{"set-package-networking-enabled",String.valueOf("allow".equals(action)),pkg};
                else throw new IllegalArgumentException("Invalid operation");
            }
            String[] cmd=new String[args.length+2];cmd[0]="/system/bin/cmd";cmd[1]="connectivity";System.arraycopy(args,0,cmd,2,args.length);
            java.lang.Process p=new ProcessBuilder(cmd).redirectErrorStream(true).start();
            try {
                if(!p.waitFor(5,TimeUnit.SECONDS))throw new IOException("Command timed out");
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                try(InputStream in=p.getInputStream()){byte[] b=new byte[512];int n;while((n=in.read(b))!=-1){if(out.size()+n>8192)throw new IOException("Unexpected output");out.write(b,0,n);}}
                String result=new String(out.toByteArray(),StandardCharsets.UTF_8).trim();
                if(p.exitValue()!=0||result.contains("Exception")||result.contains("Unknown command"))throw new IOException("Connectivity command rejected");
                reply.writeNoException();reply.writeString(result);
            }finally{p.destroyForcibly();}
        }catch(Exception e){reply.writeException(new IllegalStateException("Firewall command failed: "+action));}
        return true;
    }
}
