package college.invictus.export;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;

/** A fixed-size QR Model 2 encoder for short ASCII pass references (version 1, level L, mask 0). */
public final class PassQr {
    private static final int SIZE=21, DATA_BYTES=19, ECC_BYTES=7;
    private final boolean[][] dark=new boolean[SIZE][SIZE];
    private final boolean[][] reserved=new boolean[SIZE][SIZE];

    private PassQr(String reference) {
        byte[] data=encodeData(reference);
        byte[] codewords=java.util.Arrays.copyOf(data,DATA_BYTES+ECC_BYTES);
        byte[] parity=parity(data);
        System.arraycopy(parity,0,codewords,DATA_BYTES,ECC_BYTES);
        for(int i=0;i<SIZE;i++) {
            fixed(6,i,i%2==0);
            fixed(i,6,i%2==0);
        }
        finder(3,3); finder(SIZE-4,3); finder(3,SIZE-4);
        format();
        int bit=0;
        boolean upward=true;
        for(int right=SIZE-1;right>=1;right-=2) {
            if(right==6) right=5;
            for(int k=0;k<SIZE;k++) {
                int y=upward ? SIZE-1-k:k;
                for(int x=right;x>=right-1;x--) {
                    if(reserved[y][x]) continue;
                    boolean value=((codewords[bit/8] >>> (7-bit%8)) & 1)!=0;
                    dark[y][x]=value ^ ((x+y)%2==0);
                    bit++;
                }
            }
            upward=!upward;
        }
    }
    private static byte[] encodeData(String text) {
        if(!text.matches("[A-Z0-9]{1,17}")) throw new IllegalArgumentException("Invalid pass reference");
        byte[] bytes=text.getBytes(StandardCharsets.US_ASCII);
        StringBuilder bits=new StringBuilder("0100");
        append(bits,bytes.length,8);
        for(byte b:bytes) append(bits,b,8);
        bits.append("0000");
        byte[] data=new byte[DATA_BYTES];
        int used=bits.length()/8;
        for(int i=0;i<used;i++) data[i]=(byte)Integer.parseInt(bits.substring(i*8,i*8+8),2);
        for(int i=used;i<DATA_BYTES;i++) data[i]=(byte)((i-used)%2==0?0xec:0x11);
        return data;
    }
    private static void append(StringBuilder bits,int value,int length) {
        for(int i=length-1;i>=0;i--) bits.append((value>>>i)&1);
    }
    private static byte[] parity(byte[] data) {
        // Coefficients for the degree-seven QR Reed-Solomon generator in GF(256).
        int[] generator={127,122,154,164,11,68,117};
        byte[] remainder=new byte[ECC_BYTES];
        for(byte b:data) {
            int factor=(b ^ remainder[0]) & 255;
            for(int j=0;j<ECC_BYTES;j++) {
                int next=j+1<ECC_BYTES ? remainder[j+1]&255:0;
                remainder[j]=(byte)(next ^ multiply(generator[j],factor));
            }
        }
        return remainder;
    }
    private static int multiply(int a,int b) {
        int result=0;
        while(b!=0) {
            if((b&1)!=0) result^=a;
            b>>>=1; a<<=1;
            if((a&256)!=0) a^=0x11d;
        }
        return result;
    }
    private void fixed(int x,int y,boolean value) {
        if(x<0 || y<0 || x>=SIZE || y>=SIZE) return;
        dark[y][x]=value; reserved[y][x]=true;
    }
    private void finder(int cx,int cy) {
        for(int y=-4;y<=4;y++) for(int x=-4;x<=4;x++) {
            int ring=Math.max(Math.abs(x),Math.abs(y));
            fixed(cx+x,cy+y,ring!=2 && ring!=4);
        }
    }
    private void format() {
        final int format=0x77c4;
        for(int i=0;i<15;i++) {
            boolean bit=((format>>>i)&1)!=0;
            if(i<6) fixed(8,i,bit);
            else if(i<8) fixed(8,i+1,bit);
            else if(i==8) fixed(7,8,bit);
            else fixed(14-i,8,bit);
            if(i<8) fixed(SIZE-1-i,8,bit);
            else fixed(8,SIZE-15+i,bit);
        }
        fixed(8,SIZE-8,true);
    }
    public static byte[] png(String reference) {
        PassQr qr=new PassQr(reference);
        int scale=8, quiet=4, edge=(SIZE+2*quiet)*scale;
        BufferedImage image=new BufferedImage(edge,edge,BufferedImage.TYPE_BYTE_BINARY);
        for(int y=0;y<edge;y++) for(int x=0;x<edge;x++) {
            int row=y/scale-quiet,col=x/scale-quiet;
            boolean black=row>=0 && col>=0 && row<SIZE && col<SIZE && qr.dark[row][col];
            image.setRGB(x,y,black?0:0xffffff);
        }
        try {
            var bytes=new ByteArrayOutputStream();
            ImageIO.write(image,"png",bytes);
            return bytes.toByteArray();
        } catch(IOException ex) { throw new UncheckedIOException(ex); }
    }
}
