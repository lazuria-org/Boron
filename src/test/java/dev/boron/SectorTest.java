package dev.boron;

import java.io.*;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.*;
import java.util.zip.*;

public final class SectorTest {
    private static final class Sink extends ByteArrayOutputStream {
        int closes;
        @Override public void close() { closes++; }
    }

    static void require(boolean ok,String why) {
        if (!ok) throw new AssertionError(why);
    }

    static void write(OutputStream out,byte[] data) throws IOException {
        int middle = data.length / 2;
        out.write(data,0,middle);
        out.flush();
        if (middle < data.length) out.write(data[middle++]);
        out.write(data,middle,data.length-middle);
    }

    private static byte[] encode(byte[] data,boolean stock) throws IOException {
        Sink sink = new Sink();
        OutputStream stream = stock ? new DeflaterOutputStream(sink) : new SectorStream(sink);
        write(stream,data);
        require(sink.closes==0,"published before close");
        stream.close();
        stream.close();
        require(sink.closes==1,"did not publish exactly once");
        if (!stock) {
            try {
                stream.write(1);
                throw new AssertionError("write after close");
            } catch (IOException expected) { /* closed */ }
        }
        return sink.toByteArray();
    }

    private static void check(byte[] data,boolean fallback) throws Exception {
        byte[] coded = encode(data,false);
        byte[] original = encode(data,true);
        require(coded.length<=4090 || Arrays.equals(coded,original),"larger than one sector");
        if (fallback) require(Arrays.equals(coded,original),"stock stream changed");
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(coded);
            byte[] raw = new byte[data.length+1];
            require(inflater.inflate(raw)==data.length && inflater.finished() &&
                inflater.getRemaining()==0 && Arrays.equals(data,Arrays.copyOf(raw,data.length)),
                "incomplete or concatenated zlib member");
        } finally {
            inflater.end();
        }
    }

    private static void failure(boolean onClose) throws IOException {
        IOException failure = new IOException("fixture");
        Sink sink = new Sink();
        SectorStream stream = new SectorStream(new OutputStream() {
            @Override public void write(int b) throws IOException {
                if (!onClose) throw failure;
            }
            @Override public void close() throws IOException {
                sink.close();
                throw failure;
            }
        });
        stream.write(42);
        try {
            stream.close();
            throw new AssertionError("lost write error");
        } catch (IOException expected) {
            require(expected==failure,"wrong error");
        }
        stream.close();
        require(sink.closes==(onClose ? 1 : 0),"partial publish or retry");
    }

    public static void main(String[] args) throws Exception {
        failure(false);
        failure(true);
        Random r = new Random(173);
        for (int length : new int[]{0,1,2,4090,81920,131071,131072,131073,2097152}) {
            byte[] data = new byte[length];
            check(data,length>131072);
            r.nextBytes(data);
            check(data,length>=4090);
        }
        // Every sampled byte pair matches, yet these runs cannot fit. The estimate
        // alone must never authorize an incomplete zlib member.
        byte[] misleading = new byte[82000];
        r.nextBytes(misleading);
        for (int i=1;i<misleading.length;i+=5) misleading[i]=misleading[i-1];
        check(misleading,true);

        byte[] noise = new byte[4200];
        r.nextBytes(noise);
        for (int i=4060; i<=4100; i++) check(Arrays.copyOf(noise,i),i>=4090);
        require(!Arrays.equals(encode(new byte[82000],true),encode(new byte[82000],false)),
            "fast path not exercised");
        Sink sink = new Sink();
        try (SectorStream outer = new SectorStream(sink)) {
            for (int n=0;n<131073;n++) {
                if (n==65000) check(noise,true);
                outer.write(n);
            }
        }
        byte[] raw = new byte[131073];
        for (int n=0;n<raw.length;n++) raw[n]=(byte)n;
        require(Arrays.equals(sink.toByteArray(),encode(raw,true)),"spill lost a byte");

        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            Callable<Void> task = () -> {
                Random random = new Random(Thread.currentThread().getId());
                for (int n=0;n<32;n++) {
                    byte[] data = new byte[82000];
                    Arrays.fill(data,(byte)random.nextInt());
                    if (n%3==0) random.nextBytes(data);
                    check(data,n%3==0);
                }
                return null;
            };
            for (Future<Void> f : pool.invokeAll(Arrays.asList(task,task,task,task))) f.get();
        } finally {
            pool.shutdownNow();
        }
        System.out.println("sector compression, stock fallback, errors and concurrency passed");
    }
}
