package io.github.silvara;
import android.os.ParcelFileDescriptor;

interface IPaks {
    void destroy() = 16777114;
    String probe() = 1;
    String hash(String name) = 2;
    String put(String name, String expected, String digest, in ParcelFileDescriptor source) = 3;
    String remove(String name, String expected) = 4;
    boolean isRunning() = 5;
    String stopGame() = 6;
    String managed() = 7;
    String purge() = 8;
}
