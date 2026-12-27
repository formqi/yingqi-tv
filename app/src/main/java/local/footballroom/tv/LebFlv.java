package local.footballroom.tv;

import java.io.*;
import java.util.Arrays;

/** In-memory FLV framing for the Media3 extractor. SDK timestamps are milliseconds. */
final class LebFlv {
    static final byte[] HEADER={'F','L','V',1,5,0,0,0,9,0,0,0,0};
    private byte[] sps,pps;
    private long origin=Long.MIN_VALUE;
    private boolean videoReady,audioReady;

    private static int prefix(byte[] d,int i){
        if(i+2>=d.length||d[i]!=0||d[i+1]!=0)return 0;
        if(d[i+2]==1)return 3;
        return i+3<d.length&&d[i+2]==0&&d[i+3]==1?4:0;
    }
    private static void u24(DataOutputStream out,int n)throws IOException{
        out.writeByte(n>>16);out.writeShort(n);
    }
    private static void tag(DataOutputStream out,int kind,int time,byte[] payload)throws IOException{
        out.writeByte(kind);u24(out,payload.length);u24(out,time);
        out.writeByte(time>>>24);u24(out,0);out.write(payload);out.writeInt(11+payload.length);
    }
    byte[] frame(int kind,long pts,long dts,byte[] data)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream(data.length+96);
        DataOutputStream out=new DataOutputStream(bytes);
        if(kind>2&&origin==Long.MIN_VALUE)origin=dts;
        int time=kind<=2?0:(int)Math.max(0,dts-origin);
        ByteArrayOutputStream payload=new ByteArrayOutputStream(data.length+64);
        DataOutputStream body=new DataOutputStream(payload);
        if(kind==2||kind==5){
            if(kind==5&&!audioReady)return new byte[0];
            if(kind==2&&data.length<2)throw new IOException("AAC 配置缺失");
            audioReady=true;
            body.writeByte(0xaf);body.writeByte(kind==2?0:1);body.write(data);
            tag(out,8,time,payload.toByteArray());
        }else{
            boolean key=kind==3,changed=false;
            for(int i=0;i<data.length;){
                int n=prefix(data,i);
                if(n==0){i++;continue;}
                int start=i+n;i=start;
                while(i<data.length&&prefix(data,i)==0)i++;
                if(start==i)continue;
                int type=data[start]&31;
                if(type==7||type==8){
                    if(i-start>65535)throw new IOException("AVC 参数无效");
                    byte[] x=Arrays.copyOfRange(data,start,i);
                    if(type==7){changed|=!Arrays.equals(sps,x);sps=x;}
                    else{changed|=!Arrays.equals(pps,x);pps=x;}
                }else if(type==1||type==5||type==6){
                    key|=type==5;
                    body.writeInt(i-start);body.write(data,start,i-start);
                }
            }
            if(changed&&sps!=null&&sps.length>=4&&pps!=null){
                ByteArrayOutputStream config=new ByteArrayOutputStream();
                DataOutputStream c=new DataOutputStream(config);
                c.writeByte(0x17);c.writeInt(0);c.writeByte(1);c.write(sps,1,3);
                c.writeByte(0xff);c.writeByte(0xe1);c.writeShort(sps.length);c.write(sps);
                c.writeByte(1);c.writeShort(pps.length);c.write(pps);
                tag(out,9,time,config.toByteArray());videoReady=true;
            }
            if(kind!=1&&videoReady&&payload.size()>0){
                ByteArrayOutputStream video=new ByteArrayOutputStream(payload.size()+5);
                DataOutputStream v=new DataOutputStream(video);
                v.writeByte(key?0x17:0x27);v.writeByte(1);u24(v,(int)(pts-dts));
                payload.writeTo(video);tag(out,9,time,video.toByteArray());
            }
        }
        return bytes.toByteArray();
    }
}
