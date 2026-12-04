package local.aicodeck.pro8.cast;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;

/** Main-thread edit transactions tied to one connection, source generation and AX focus. */
final class CastEditQueue {
    interface Status { void show(String text, boolean review); }

    private static final long DEADLINE = 2000;
    private static final int LIMIT = 32, BYTE_LIMIT = 128 * 1024;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Deque<Edit> queue = new ArrayDeque<>();
    private final Status status;
    private CastConnection connection;
    private long generation, focusRequest, editRequest, nextId;
    private byte[] token;
    private Edit current;
    private int bytes;
    private boolean review;

    private static final class Edit {
        final int operation;
        final byte[] bytes;
        final long id, queuedAt = SystemClock.uptimeMillis();
        Edit(int operation, byte[] bytes, long id) {
            this.operation=operation;
            this.bytes=bytes;
            this.id=id;
        }
    }

    CastEditQueue(Status status) { this.status=status; }

    boolean needsReview() { return review; }

    void prompt() {
        status.show(review ? "结果未确认，请检查远端" : token == null ? "请点 Mac 编辑位置" : "编辑焦点已就绪", review);
    }

    void acknowledge() {
        interrupt();
        review = false;
        prompt();
    }

    void interrupt() {
        if (current != null) review = true;
        handler.removeCallbacksAndMessages(null);
        if (connection != null && token != null) connection.revokeFocus(token,generation);
        queue.clear();
        current = null;
        token = null;
        connection = null;
        generation = focusRequest = editRequest = 0;
        bytes = 0;
        prompt();
    }

    void bind(CastConnection from, long source, long click) {
        interrupt();
        if (review || click == 0) return;
        long request = from.bindFocus(click,source);
        if (request == 0) return;
        connection=from;
        generation=source;
        focusRequest=request;
        status.show("正在确认 Mac 编辑焦点…",false);
        handler.postDelayed(() -> {
            if (connection==from && focusRequest==request) interrupt();
        }, DEADLINE);
    }

    boolean focusResult(CastConnection from, long source, long request, int result, byte[] credential) {
        if (connection!=from || generation!=source) return false;
        if (request==0 && token!=null && Arrays.equals(token,credential)) {
            interrupt();
            return false;
        }
        if (request!=focusRequest || request==0) return false;
        focusRequest=0;
        if (result!=0) {
            prompt();
            return false;
        }
        token=credential.clone();
        prompt();
        return true;
    }

    boolean text(String value) {
        if (value.isEmpty() || value.length()>CastConnection.TEXT_LIMIT ||
            value.codePoints().anyMatch(cp -> cp<32 || (cp>=127 && cp<=159))) {
            status.show("请缩短文本，换行与 Tab 使用编辑键",review);
            return false;
        }
        byte[] data=value.getBytes(StandardCharsets.UTF_8);
        if (data.length>CastConnection.TEXT_LIMIT) {
            status.show("文字超过 64 KiB，请缩短后输入",review);
            return false;
        }
        return enqueue(1,data);
    }

    boolean key(int code,int flags) {
        return enqueue(2,new byte[]{2,(byte)code,(byte)flags});
    }

    private boolean enqueue(int operation,byte[] data) {
        if (review || token==null || connection==null) {prompt(); return false;}
        if (queue.size()>=LIMIT || bytes+data.length>BYTE_LIMIT) {
            interrupt();
            review=true;
            status.show("输入已暂停，请检查远端后重新选点",true);
            return false;
        }
        queue.addLast(new Edit(operation,data,++nextId));
        bytes += data.length;
        drain();
        return true;
    }

    private void drain() {
        if (review || current!=null || queue.isEmpty() || token==null || connection==null) return;
        Edit next=queue.removeFirst();
        bytes-=next.bytes.length;
        if (SystemClock.uptimeMillis()-next.queuedAt >= DEADLINE) {
            interrupt();
            review=true;
            status.show("输入已超期，请核对远端后重新选点",true);
            return;
        }
        long sent=connection.sendEdit(token,next.id,next.operation,next.bytes,generation);
        if (sent==0) {
            interrupt();
            return;
        }
        current=next;
        editRequest=sent;
        handler.postDelayed(() -> {
            if (current==next && editRequest==sent) interrupt();
        },DEADLINE);
    }

    void editResult(CastConnection from,long source,long request,int result,byte[] credential,long transaction) {
        if (connection!=from || generation!=source || current==null || request!=editRequest ||
            current.id!=transaction || !Arrays.equals(credential,token)) return;
        if (result==0) {
            current=null;
            editRequest=0;
            drain();
        } else if (result==2) {
            current=null;
            interrupt();
            status.show("Mac 编辑焦点已失效，请重新点选",false);
        } else if (result!=4) {
            interrupt();
        }
    }
}
