package id.mieyou.kasir;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Intent;
import android.content.pm.PackageManager;
import androidx.core.content.FileProvider;
import android.content.ClipData;
import java.io.File;
import java.io.FileOutputStream;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.os.Bundle;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.util.Set;
import java.util.UUID;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;

public class MainActivity extends Activity {
    private WebView web;
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private static final String QRIS = "00020101021126570011ID.DANA.WWW011893600915303651107702090365110770303UMI51440014ID.CO.QRIS.WWW0215ID10266277676700303UMI5204581253033605802ID5909MIE & YOU6008Pemalang6105523576304B56A";
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new Bridge(), "Android");
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
    }
    private boolean hasBluetoothPermission() {
        return Build.VERSION.SDK_INT < 31 ||
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }
    public class Bridge {
        @JavascriptInterface public String appName() { return "Mie & You Kasir"; }
        @JavascriptInterface public String qrisImage() {
            try {
                BitMatrix matrix = new MultiFormatWriter().encode(QRIS, BarcodeFormat.QR_CODE, 420, 420);
                Bitmap bmp = Bitmap.createBitmap(420, 420, Bitmap.Config.RGB_565);
                for (int y=0;y<420;y++) for (int x=0;x<420;x++) bmp.setPixel(x,y,matrix.get(x,y)?0xFF000000:0xFFFFFFFF);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                bmp.compress(Bitmap.CompressFormat.PNG,100,out);
                return "data:image/png;base64,"+Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP);
            } catch(Exception e) { return ""; }
        }
        @JavascriptInterface public String pairedPrinters() {
            if (!hasBluetoothPermission()) {
                runOnUiThread(() -> requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 71));
                return "[]";
            }
            try {
                BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
                if (adapter == null || !adapter.isEnabled()) return "[]";
                org.json.JSONArray arr = new org.json.JSONArray();
                Set<BluetoothDevice> devices = adapter.getBondedDevices();
                for (BluetoothDevice d : devices) {
                    org.json.JSONObject item = new org.json.JSONObject();
                    item.put("name", d.getName() == null ? "Printer Bluetooth" : d.getName());
                    item.put("address", d.getAddress());
                    arr.put(item);
                }
                return arr.toString();
            } catch (Exception e) { return "[]"; }
        }
        @JavascriptInterface public String printImage(String address, String base64, int width, int height) {
            if (!hasBluetoothPermission()) {
                runOnUiThread(() -> requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 71));
                return "IZIN_BLUETOOTH";
            }
            BluetoothSocket socket = null;
            try {
                byte[] raw = Base64.decode(base64, Base64.DEFAULT);
                Bitmap bmp = BitmapFactory.decodeByteArray(raw,0,raw.length);
                if (bmp == null) return "GAMBAR_TIDAK_VALID";
                int w = Math.min(384, Math.min(width,bmp.getWidth()));
                int h = Math.min(height,bmp.getHeight());
                Bitmap scaled = Bitmap.createScaledBitmap(bmp,w,h,false);
                int bytesPerRow=(w+7)/8;
                BluetoothAdapter adapter=BluetoothAdapter.getDefaultAdapter();
                if(adapter==null || !adapter.isEnabled()) return "BLUETOOTH_NONAKTIF";
                socket=adapter.getRemoteDevice(address).createRfcommSocketToServiceRecord(SPP);
                socket.connect();
                OutputStream out=socket.getOutputStream();
                out.write(new byte[]{0x1B,0x40,0x1B,0x61,0x01});
                for(int top=0;top<h;top+=256){
                    int band=Math.min(256,h-top);
                    out.write(new byte[]{0x1D,0x76,0x30,0x00,(byte)(bytesPerRow&255),(byte)((bytesPerRow>>8)&255),(byte)(band&255),(byte)((band>>8)&255)});
                    byte[] row=new byte[bytesPerRow];
                    for(int y=0;y<band;y++){
                        java.util.Arrays.fill(row,(byte)0);
                        for(int x=0;x<w;x++){
                            int c=scaled.getPixel(x,top+y);
                            int lum=(android.graphics.Color.red(c)*299+android.graphics.Color.green(c)*587+android.graphics.Color.blue(c)*114)/1000;
                            if(lum<170) row[x/8]|=(byte)(0x80>>(x%8));
                        }
                        out.write(row);
                    }
                }
                out.write(new byte[]{0x1B,0x61,0x00,10,10,10,0x1D,0x56,0x00});
                out.flush();
                return "OK";
            } catch(Exception e){return "GAGAL: "+e.getMessage();}
            finally{try{if(socket!=null)socket.close();}catch(Exception ignored){}}
        }
        @JavascriptInterface public String printReceipt(String address, String receipt) {
            if (!hasBluetoothPermission()) {
                runOnUiThread(() -> requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 71));
                return "IZIN_BLUETOOTH";
            }
            BluetoothSocket socket = null;
            try {
                BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
                if (adapter == null || !adapter.isEnabled()) return "BLUETOOTH_NONAKTIF";
                socket = adapter.getRemoteDevice(address).createRfcommSocketToServiceRecord(SPP);
                socket.connect();
                OutputStream out = socket.getOutputStream();
                out.write(new byte[]{0x1B,0x40});
                out.write(receipt.getBytes(Charset.forName("CP437")));
                out.write(new byte[]{10,10,10,0x1D,0x56,0x00});
                out.flush();
                return "OK";
            } catch (Exception e) { return "GAGAL: " + e.getMessage(); }
            finally { try { if (socket != null) socket.close(); } catch (Exception ignored) {} }
        }
        @JavascriptInterface public void share(String text) {
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_TEXT, text);
                startActivity(Intent.createChooser(i, "Bagikan"));
            });
        }
        @JavascriptInterface public String shareImage(String base64) {
            try {
                byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                File file = new File(getCacheDir(), "mie-you-struk.png");
                try (FileOutputStream fos = new FileOutputStream(file)) { fos.write(bytes); }
                android.net.Uri uri = FileProvider.getUriForFile(MainActivity.this, getPackageName()+".fileprovider", file);
                Intent intent = new Intent(Intent.ACTION_SEND);
                intent.setType("image/png");
                intent.putExtra(Intent.EXTRA_STREAM, uri);
                intent.setClipData(ClipData.newUri(getContentResolver(), "Struk Mie & You", uri));
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                runOnUiThread(() -> startActivity(Intent.createChooser(intent, "Kirim gambar struk")));
                return "OK";
            } catch (Exception e) { return "GAGAL: " + e.getMessage(); }
        }
    }
    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == 71 && web != null) web.evaluateJavascript("if(window.refreshPrinters)refreshPrinters()", null);
    }
    @Override public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack(); else super.onBackPressed();
    }
}