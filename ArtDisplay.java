package br.com.tomatedisplay;

import android.hardware.usb.*;
import android.graphics.Bitmap;
import java.io.*;
import java.nio.*;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.math.BigInteger;
import java.util.Arrays;
import javax.crypto.Cipher;

// Experimental implementation of the published eM3499 USB protocol.
final class ArtDisplay implements AutoCloseable {
    static final int VID=0x33c3, PID=0x0e02;
    private static final int FRAME=0xa1c62b01, DEV=0xa1c62b10, HOST=0xa1c62b11;
    private static final String PUBLIC_KEY =
        "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAybdtvB1uNA4XICh+xJi1"+
        "KJWO0GYal4lNiW69zSMIJFGzb2wkiFBX2txFaH5ZYh0TYdwmjzBqinzTsWhIasW3"+
        "rl9QN5cv73zFalO3J4hADXz1g7hlHVB0BKDD280NUKUGAbwDv+KMHTprs+B/T4QU"+
        "a0s4RBNnN4fMPk2H0UAWU1jKAvMYjh/YR+MLYbl04ZCLlOfX9zQjRBVan7aLARQg"+
        "v5QRahAlAoBsYK864VrBKq91lRCXt4XP5d/sDtZM7kGcpLi2i4xHtRct37M+bkZv"+
        "Lf/3aVpAVsqZy5P2NXEe6HMv4Q+YP6QKz2wuk3xWYHWFn+88ydjv394tN28rjl56"+
        "hwIDAQAB";
    private UsbDeviceConnection conn;
    private UsbInterface iface;
    private UsbEndpoint in,out;
    int width,height,fps,format,version,chip;
    int seq;
    static UsbDevice find(UsbManager m) {
        for (UsbDevice d:m.getDeviceList().values()) if(d.getVendorId()==VID && d.getProductId()==PID) return d;
        return null;
    }
    static byte[] header(int magic,int len,int seq,int format) {
        return ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN).putInt(magic).putInt(len).putShort((short)seq).putShort((short)format).putInt(0).putInt(magic).array();
    }
    ArtDisplay(UsbManager m, UsbDevice d) throws Exception {
        try {
            if(d==null || !m.hasPermission(d)) throw new IOException("Sem dispositivo/permissão USB");
            conn=m.openDevice(d); if(conn==null) throw new IOException("Não abriu USB");
            for(int i=0;i<d.getInterfaceCount();i++) { UsbInterface f=d.getInterface(i); if(f.getId()==0 && f.getAlternateSetting()==0 && f.getInterfaceClass()==255) {iface=f; break;} }
            if(iface==null) throw new IOException("Interface 0 de vídeo não encontrada");
            if(!conn.claimInterface(iface,true)) throw new IOException("Interface USB ocupada");
            for(int i=0;i<iface.getEndpointCount();i++) { UsbEndpoint e=iface.getEndpoint(i); if(e.getType()!=UsbConstants.USB_ENDPOINT_XFER_BULK) continue; if(e.getDirection()==UsbConstants.USB_DIR_IN) in=e; else out=e; }
            if(in==null||out==null) throw new IOException("Endpoints bulk ausentes");
            byte[] data=new byte[160]; int n=conn.controlTransfer(0xc0,0,0,0,data,data.length,1500);
            if(n<16) throw new IOException("Leitura de parâmetros falhou: "+n);
            ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            version=b.getShort()&65535; chip=b.getShort()&65535; format=b.getShort()&65535; b.getShort(); b.getShort(); width=b.getShort()&65535; height=b.getShort()&65535; fps=b.getShort()&65535;
            if(width<16||height<16||width>4096||height>4096||((long)width*height)>9000000) throw new IOException("Modo inválido: "+mode());
            if(format!=16) throw new IOException("Formato não implementado: "+mode());
        } catch(Exception e) { close(); throw e; }
    }
    String mode(){return width+" × "+height+" / "+fps+" FPS / formato 0x"+Integer.toHexString(format)+" / chip "+chip;}
    void write(byte[] data) throws IOException {
        for(int p=0;p<data.length;) {int n=conn.bulkTransfer(out,data,p,Math.min(4096,data.length-p),1500); if(n<=0) throw new IOException("Falha bulk OUT em "+p+": "+n); p+=n;}
    }
    byte[] read() throws IOException {byte[] b=new byte[256]; int n=conn.bulkTransfer(in,b,b.length,1500);if(n<=0)throw new IOException("Falha bulk IN: "+n);return Arrays.copyOf(b,n);}
    void authenticate() throws Exception {
        RSAPublicKey key=(RSAPublicKey)KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(java.util.Base64.getDecoder().decode(PUBLIC_KEY)));
        byte[] challenge=new byte[32]; new SecureRandom().nextBytes(challenge);
        Cipher cipher=Cipher.getInstance("RSA/ECB/PKCS1Padding"); cipher.init(Cipher.ENCRYPT_MODE,key);
        write(header(DEV,256,0,0));write(cipher.doFinal(challenge));
        if(!Arrays.equals(read(),challenge)) throw new IOException("Autenticação do display rejeitada (fase 1)");
        write(header(HOST,256,0,0));byte[] signed=read();
        if(signed.length!=256) throw new IOException("Resposta RSA inválida");
        BigInteger s=new BigInteger(1,signed); if(s.compareTo(key.getModulus())>=0)throw new IOException("RSA fora do intervalo");
        byte[] raw=s.modPow(key.getPublicExponent(),key.getModulus()).toByteArray();byte[] block=new byte[256];
        int count=Math.min(raw.length,256);System.arraycopy(raw,raw.length-count,block,256-count,count);
        int p=2;while(p<block.length&&(block[p]&255)==255)p++;
        if(block[0]!=0||block[1]!=1||p<10||p>=255||block[p]!=0)throw new IOException("Autenticação do host rejeitada (fase 2)");
        write(Arrays.copyOfRange(block,p+1,block.length));
    }
    void frame(Bitmap image,int quality) throws IOException {
        ByteArrayOutputStream buf=new ByteArrayOutputStream(); if(!image.compress(Bitmap.CompressFormat.JPEG,quality,buf))throw new IOException("Falha ao gerar JPEG");
        byte[] jpg=buf.toByteArray();write(header(FRAME,jpg.length,seq++,16));write(jpg);
    }
    public void close(){if(conn!=null){if(iface!=null)conn.releaseInterface(iface);conn.close();conn=null;}}
}
