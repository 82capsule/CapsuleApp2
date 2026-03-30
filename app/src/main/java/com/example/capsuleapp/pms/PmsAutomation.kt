package com.example.capsuleapp.pms

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.MainThread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.Channel
import org.json.JSONArray
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

private const val TAG = "PmsAutomation"

/**
 * 기존 자동화 기능(로그인/조회/파싱/상세열기/날짜/객실변경/저장)을 모두 보존.
 * 추가:
 *  - swapRooms(...) : 만실 상황에서 A방과 B방 예약을 서로 스왑(타깃을 소스방으로 이동 → 소스를 타깃방으로 이동).
 *  - 상세 로그 보강(각 스텝별 결과/실패 원인 추적).
 */
class PmsAutomation private constructor(
    private val appContext: Context,
    private val scope: CoroutineScope
) {

    // ---------------- UI 로그 콜백 ----------------
    private var uiLogger: ((String) -> Unit)? = null
    fun setUiLogger(cb: ((String) -> Unit)?) { uiLogger = cb }
    private fun uiLog(msg: String) {
        Log.d(TAG, msg)
        uiLogger?.invoke(msg)
    }

    // Bridge 채널
    private val bridgeCh = Channel<String>(Channel.BUFFERED)

    // JS -> Android 브리지
    inner class Bridge {
        @JavascriptInterface
        fun post(msg: String) {
            uiLog("BRIDGE> $msg")
            bridgeCh.trySend(msg)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private val internalWebView: WebView = WebView(appContext).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.loadsImagesAutomatically = false
        settings.setSupportZoom(false)
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.mediaPlaybackRequiresUserGesture = false

        CookieManager.getInstance().setAcceptCookie(true)
        addJavascriptInterface(Bridge(), "AndroidBridge")

        webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(cm: ConsoleMessage?): Boolean {
                uiLog("JS> ${cm?.message() ?: ""}")
                return super.onConsoleMessage(cm)
            }
            override fun onJsAlert(
                view: WebView?, url: String?, message: String?, result: JsResult?
            ): Boolean {
                uiLog("alert: $message")
                result?.confirm(); return true
            }
            override fun onJsConfirm(
                view: WebView?, url: String?, message: String?, result: JsResult?
            ): Boolean {
                uiLog("confirm: $message")
                result?.confirm(); return true
            }
            override fun onJsPrompt(
                view: WebView?, url: String?, message: String?, defaultValue: String?, result: JsPromptResult?
            ): Boolean {
                uiLog("prompt: $message")
                result?.confirm(""); return true
            }
        }

        webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                uiLog("onPageStarted: $url")
            }
            override fun onPageFinished(view: WebView?, url: String?) {
                uiLog("onPageFinished: $url")
            }
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?) = false
        }

        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        visibility = View.INVISIBLE // 자동화용: 화면에 보이지 않게
    }

    /** Compose에서 붙일 WebView */
    fun obtainView(): WebView = internalWebView

    companion object {
        @Volatile private var inst: PmsAutomation? = null
        fun get(context: Context, scope: CoroutineScope): PmsAutomation =
            inst ?: synchronized(this) {
                inst ?: PmsAutomation(context.applicationContext, scope).also { inst = it }
            }
    }

    // ---------------- JS/유틸 ----------------
    @MainThread private fun loadUrl(url: String) {
        uiLog("loadUrl → $url")
        internalWebView.loadUrl(url)
    }

    private suspend fun pause(ms: Long) { delay(ms) }

    private suspend fun js(script: String): String = suspendCoroutine { cont ->
        internalWebView.evaluateJavascript(script) { r ->
            cont.resume(r?.trim('"') ?: "")
        }
    }

    private fun String.quoteJs(): String =
        "\"" + replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private fun buildForEachDoc(jsBody: String): String = """
      (function(){
        function collect(win, arr){
          try { arr.push(win.document); } catch(e){}
          try { for (let i=0;i<win.frames.length;i++) collect(win.frames[i], arr); } catch(e){}
        }
        const docs=[]; collect(window, docs);
        ${jsBody}
      })();
    """.trimIndent()

    private fun setValueWithEvents(selector: String, value: String) = buildForEachDoc("""
        for (const d of docs){
          const el = d.querySelector(${selector.quoteJs()});
          if (!el) continue;
          el.focus && el.focus();
          el.value = ${value.quoteJs()};
          el.dispatchEvent(new Event('input', {bubbles:true}));
          el.dispatchEvent(new Event('change', {bubbles:true}));
          el.blur && el.blur();
          return "OK";
        }
        return "NO_EL";
    """.trimIndent())

    private fun clickSelector(selector: String) = buildForEachDoc("""
        for (const d of docs){
          const b = d.querySelector(${selector.quoteJs()});
          if (!b) continue;
          b.removeAttribute && b.removeAttribute('disabled');
          const ev = new MouseEvent('click',{bubbles:true, cancelable:true, view:window});
          b.dispatchEvent(ev); b.click && b.click(); return "CLICKED";
        }
        return "NO_BTN";
    """.trimIndent())

    private suspend fun waitForSelector(css: String, timeoutMs: Long): Boolean =
        withContext(Dispatchers.Main) {
            val start = SystemClock.elapsedRealtime()
            while (SystemClock.elapsedRealtime() - start < timeoutMs) {
                val v = js(buildForEachDoc("for (const d of docs){ if (d.querySelector(${css.quoteJs()})) return 'OK'; } return 'NO';"))
                if (v == "OK") return@withContext true
                delay(150)
            }
            false
        }

    // 두 종류 카운트: 전체 tr.reveRow, 그리고 ACNO 있는 행
    private suspend fun countRowsPair(): Pair<Int, Int> = withContext(Dispatchers.Main) {
        val s = buildForEachDoc("""
          for (const d of docs){
            const all = d.querySelectorAll('tr.reveRow');
            if (all && all.length){
              let withAc = 0;
              all.forEach(tr=>{
                const ac = tr.querySelector('input[name="reve_tran_acno"]');
                if (ac && String(ac.value||'').trim().length) withAc++;
              });
              return all.length + '|' + withAc;
            }
          }
          return '0|0';
        """.trimIndent())
        val r = js(s)
        val parts = r.split('|')
        val a = parts.getOrNull(0)?.toIntOrNull() ?: 0
        val b = parts.getOrNull(1)?.toIntOrNull() ?: 0
        a to b
    }

    // 행 수가 안정화될 때까지 대기
    private suspend fun waitForStableRows(
        minRows: Int,
        timeoutMs: Long = 20_000,
        stableTicks: Int = 4
    ): Int? = withContext(Dispatchers.Main) {
        var last = -1
        var stable = 0
        var best = 0
        var got: Int? = null

        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            val (all, ac) = countRowsPair()
            val n = ac
            best = kotlin.math.max(best, n)
            if (n == last) stable++ else { last = n; stable = 1 }

            uiLog("대기중: rowsAll=$all rowsAc=$ac (stable=$stable)")

            if (n >= minRows && stable >= stableTicks) {
                got = n
                break
            }
            delay(400)
        }

        if (got != null) {
            uiLog("결과 안정화: rows=$got, best=$best, stableTicks=$stableTicks")
        } else {
            uiLog("안정화 타임아웃: best=$best / minRows=$minRows")
        }
        got
    }

    // --------- Base64(JSON) 브리지 경로 ----------
    private fun fixDate(d: String): String {
        val s = d.filter { it.isDigit() }.take(8)
        return if (s.length == 8) "${s.substring(0,4)}-${s.substring(4,6)}-${s.substring(6,8)}" else d
    }

    private suspend fun fetchRowsB64ViaBridge(timeoutMs: Long = 4_000): String = withContext(Dispatchers.Main) {
        // 이전 남은 메시지 비우기
        while (true) {
            val r = bridgeCh.tryReceive()
            if (!r.isSuccess) break
        }

        val script = buildForEachDoc("""
          (function(){
            try {
              // 1) 유효행 많은 문서 선택
              var bestD = null, bestWithAc = -1, bestIdx = -1;
              for (var di=0; di<docs.length; di++){
                var d = docs[di];
                var trs = d.querySelectorAll('tr.reveRow');
                if (!trs || !trs.length) continue;
                var withAc = 0;
                for (var i=0;i<trs.length;i++){
                  var ac = trs[i].querySelector('input[name="reve_tran_acno"]');
                  if (ac && String(ac.value||'').trim().length) withAc++;
                }
                if (withAc > bestWithAc) { bestWithAc = withAc; bestD = d; bestIdx = di; }
              }

              if (!bestD || bestWithAc <= 0){
                try{ AndroidBridge.post("PACK_B64 rows=0 docIdx="+bestIdx+" withAc="+bestWithAc); }catch(_){}
                AndroidBridge.post("B64:");
                return "OK";
              }

              // 2) 베스트 문서 파싱
              var trs2 = bestD.querySelectorAll('tr.reveRow');
              var out = [];
              var seen = {};
              function gv(tr, n){
                var inp = tr.querySelector('input[name="'+n+'"]');
                return inp ? String(inp.value||'').trim() : '';
              }
              function tTitle(tr, ix){
                var tds = tr.querySelectorAll('td[title]');
                var el = (tds && tds.length>ix) ? tds[ix] : null;
                return el ? String(el.getAttribute('title')||'').trim() : '';
              }
              for (var k=0;k<trs2.length;k++){
                var tr = trs2[k];
                var ac = tr.querySelector('input[name="reve_tran_acno"]');
                if (!ac || !String(ac.value||'').trim().length) continue;
                var oacno = tr.getAttribute('data-oacno') || '';
                var rseq  = tr.getAttribute('data-rseq')  || '';
                var key   = oacno + '_' + rseq;
                if (seen[key]) continue;
                seen[key] = true;
                var rec = [
                  tTitle(tr, 1),              // A
                  gv(tr,'reve_tran_acno'),    // B
                  oacno,                      // C
                  gv(tr,'reve_tran_rono'),    // D
                  gv(tr,'rtype_name'),        // E
                  gv(tr,'reve_tran_rcnt'),    // F
                  gv(tr,'reve_tran_adat'),    // G
                  gv(tr,'reve_tran_days'),    // H
                  gv(tr,'reve_tran_ddat'),    // I
                  gv(tr,'reve_tran_adult'),   // J
                  gv(tr,'reve_tran_child'),   // K
                  gv(tr,'reve_mast_rname'),   // L
                  tTitle(tr, 13),             // M
                  gv(tr,'reve_tran_gname'),   // N
                  '대기중'                    // O
                ];
                out.push(rec);
              }

              var json = JSON.stringify(out || []);
              var b64  = btoa(unescape(encodeURIComponent(json)));
              try{ AndroidBridge.post("PACK_B64 rows="+out.length+" docIdx="+bestIdx+" withAc="+bestWithAc+" bytes="+json.length); }catch(_){}
              AndroidBridge.post("B64:"+b64);
              return "OK";
            } catch(e) {
              try{ AndroidBridge.post("ERR:"+ (e && e.message ? e.message : String(e))); }catch(_){}
              AndroidBridge.post("B64:");
              return "ERR";
            }
          })();
        """.trimIndent())

        // 실행(리턴값은 무시; 결과는 브리지로)
        js(script)

        // 채널에서 B64 대기
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        var payload: String? = null
        while (SystemClock.elapsedRealtime() < deadline) {
            val msg = bridgeCh.receiveCatching().getOrNull() ?: break
            if (msg.startsWith("B64:")) {
                payload = msg.removePrefix("B64:")
                break
            }
        }
        payload ?: ""
    }

    private fun rowsFromB64(b64: String): List<List<String>> {
        if (b64.isBlank()) return emptyList()
        return try {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            val json  = String(bytes, Charsets.UTF_8)
            val arr   = JSONArray(json)
            val out   = ArrayList<List<String>>(arr.length())
            for (i in 0 until arr.length()) {
                val rowA  = arr.getJSONArray(i)
                val cells = ArrayList<String>(15)
                for (j in 0 until 15) {
                    val v = if (j < rowA.length()) rowA.optString(j, "") else ""
                    cells.add(v ?: "")
                }
                cells[6] = fixDate(cells[6]) // G
                cells[8] = fixDate(cells[8]) // I
                out.add(cells)
            }
            out
        } catch (t: Throwable) {
            uiLog("✖ B64→JSON 파싱 예외: ${t.message}")
            emptyList()
        }
    }

    private suspend fun parseRowsWithRetry(
        attempts: Int = 5,
        delayMsBetween: Long = 700
    ): List<List<String>> = withContext(Dispatchers.Main) {
        repeat(attempts) { idx ->
            val b64 = fetchRowsB64ViaBridge()
            val rows2D = rowsFromB64(b64)
            if (rows2D.isNotEmpty()) return@withContext rows2D
            uiLog("파싱 재시도 ${idx+1}/$attempts (행=0)")
            delay(delayMsBetween)
        }
        emptyList()
    }

    // ---------------- 로그인/네비 ----------------
    /** 로그인 페이지에서 ID/PW 입력 후 대시보드로 진입 */
    suspend fun login(): Boolean = withContext(Dispatchers.Main) {
        try {
            loadUrl("https://82capsule.oapms.co.kr/login")
            if (!waitForSelector("#id.login_inp.login_inp01", 10_000)) {
                uiLog("✖ 로그인 폼 감지 실패"); return@withContext false
            }
            val setId = js(setValueWithEvents("#id.login_inp.login_inp01", "82capsule"))
            val setPw = js(setValueWithEvents("#password.login_inp.login_inp02", "1"))
            uiLog("ID=$setId, PW=$setPw")

            val clk  = js(clickSelector("#loginBtn.login_btn"))
            uiLog("LOGIN click → $clk")
            pause(1200)
            CookieManager.getInstance().flush()

            // 대시보드 요소가 있거나 로그인 폼이 사라졌으면 OK
            val ok = waitForSelector("#main_wrap, #container", 10_000) ||
                    !waitForSelector("#id.login_inp.login_inp01", 1000)
            uiLog("로그인 후 상태=${if (ok) "OK" else "NG"}")
            ok
        } catch (t: Throwable) {
            uiLog("✖ 로그인 예외: ${t.message}"); false
        }
    }

    /** 예약 검색 페이지 진입 */
    suspend fun openSearchPage(): Boolean = withContext(Dispatchers.Main) {
        loadUrl("https://82capsule.oapms.co.kr/kor/fo/reve/RoomReveSearchFrm")
        val ok = waitForSelector("#reve_tran_adat_from", 10_000)
        uiLog("검색 페이지 로드 상태=$ok")
        ok
    }

    /** 날짜 세팅 + CHECK-IN 필터 해제 + 조회 클릭 (원-클릭 내부에서 사용) */
    suspend fun setDateRangeAndSearch(from: String, to: String): Boolean = withContext(Dispatchers.Main) {
        uiLog("날짜 입력 및 조회 클릭")
        uiLog("날짜 세팅: $from ~ $to")
        val a = js(setValueWithEvents("#reve_tran_adat_from", from))
        val b = js(setValueWithEvents("#reve_tran_adat_to", to))
        uiLog("입력 결과: from=$a, to=$b")

        val uncheck = js(buildForEachDoc("""
          for (const d of docs){
            const cb = d.querySelector('input.searchCheck[type="checkbox"]');
            if (cb && cb.checked){
              cb.checked = false;
              cb.classList && cb.classList.remove('off');
              cb.dispatchEvent(new Event('change',{bubbles:true}));
              return "UNCHECKED";
            }
          } return "OK";
        """.trimIndent()))
        uiLog("CHECK-IN 필터 해제=$uncheck")

        val click = js(clickSelector("#btnSearch"))
        uiLog("검색 버튼 클릭=$click")

        // 결과 로우 감시
        val ok = waitForSelector("tr.reveRow", 12_000)
        if (ok) {
            uiLog("문서 로드 완료=OK")
        }
        ok
    }

    // ---------------- 공개: 리스트 모델 ----------------
    data class PmsObj(
        val A: String, val B: String, val C: String, val D: String, val E: String,
        val F: String, val G: String, val H: String, val I: String, val J: String,
        val K: String, val L: String, val M: String, val N: String, val O: String
    )

    /** from~to 조회 전 과정을 포함해서 `PmsObj` 리스트 반환(원-클릭) */
    suspend fun fetchPmsRows(from: String, to: String): List<PmsObj> = withContext(Dispatchers.Main) {
        // 1) 검색 페이지 진입
        if (!openSearchPage()) {
            uiLog("✖ 검색 페이지 진입 실패"); return@withContext emptyList()
        }

        // 2) 날짜 입력 + 조회
        if (!setDateRangeAndSearch(from, to)) {
            uiLog("✖ 조회 버튼/초기 로우 감지 실패"); return@withContext emptyList()
        }

        // 3) 행 안정화 대기 (최소 1행, 4틱 연속 동일)
        val stabilized = waitForStableRows(minRows = 1, timeoutMs = 20_000, stableTicks = 4)
        if (stabilized == null || stabilized <= 0) {
            uiLog("✖ 결과 0건 또는 안정화 실패"); return@withContext emptyList()
        }

        // 4) DOM 파싱 (Bridge+Base64 경로, 여러 번 재시도)
        val rows2D = parseRowsWithRetry(attempts = 5, delayMsBetween = 700)
        uiLog("파싱 결과 행=${rows2D.size}")

        // 5) 2D → 객체
        rows2D.map { r ->
            PmsObj(
                A = r.getOrNull(0) ?: "",
                B = r.getOrNull(1) ?: "",
                C = r.getOrNull(2) ?: "",
                D = r.getOrNull(3) ?: "",
                E = r.getOrNull(4) ?: "",
                F = r.getOrNull(5) ?: "",
                G = r.getOrNull(6) ?: "",
                H = r.getOrNull(7) ?: "",
                I = r.getOrNull(8) ?: "",
                J = r.getOrNull(9) ?: "",
                K = r.getOrNull(10) ?: "",
                L = r.getOrNull(11) ?: "",
                M = r.getOrNull(12) ?: "",
                N = r.getOrNull(13) ?: "",
                O = r.getOrNull(14) ?: "대기중"
            )
        }
    }

    // ---------------- 🔎 예약 검색(필터 기반) ----------------
    suspend fun fetchPmsRowsByFilters(
        checkInFrom: String? = null,
        checkInTo: String? = null,
        guestName: String? = null,
        bookingNo: String? = null,
        acctNo: String? = null,
        excludeCheckedIn: Boolean = false
    ): List<PmsObj> = withContext(Dispatchers.Main) {

        // 0) 최소 하나는 들어왔는지 확인
        val any = listOf(checkInFrom, checkInTo, guestName, bookingNo, acctNo)
            .any { !it.isNullOrBlank() } || excludeCheckedIn
        if (!any) {
            uiLog("⚠ 검색 파라미터 없음"); return@withContext emptyList()
        }

        // 1) 페이지 진입
        if (!openSearchPage()) {
            uiLog("✖ 검색 페이지 진입 실패"); return@withContext emptyList()
        }

        // 2) 각 필드 채우기
        suspend fun setFirst(selectors: List<String>, value: String): String {
            for (sel in selectors) {
                val r = js(setValueWithEvents(sel, value))
                if (r == "OK") return "OK"
            }
            return "NO_EL"
        }

        checkInFrom?.takeIf { it.isNotBlank() }?.let {
            uiLog("입력: 체크인 From=$it")
            setFirst(listOf("#reve_tran_adat_from", "input[name='reve_tran_adat_from']"), it)
        }
        checkInTo?.takeIf { it.isNotBlank() }?.let {
            uiLog("입력: 체크인 To=$it")
            setFirst(listOf("#reve_tran_adat_to", "input[name='reve_tran_adat_to']"), it)
        }

        guestName?.takeIf { it.isNotBlank() }?.let {
            uiLog("입력: 이름=$it")
            setFirst(listOf("#reve_tran_gname", "input[name='txtGuest']"), it)
        }
        bookingNo?.takeIf { it.isNotBlank() }?.let {
            uiLog("입력: 예약번호=$it")
            setFirst(listOf("#reve_tran_rono","input[name='reve_tran_rono']","input[name='txtReveNo']"), it)
        }
        acctNo?.takeIf { it.isNotBlank() }?.let {
            uiLog("입력: ACCT=$it")
            setFirst(listOf("#reve_tran_acno","input[name='reve_tran_acno']","input[name='txtAcNo']"), it)
        }

        // 3) 체크인 내역 제외 토글
        suspend fun setExclude(desired: Boolean): String {
            val want = if (desired) "true" else "false"
            val script = buildForEachDoc("""
              for (const d of docs){
                const cb = d.querySelector('#chkCheckIn');
                const hid = d.querySelector('input[name="chkCheckIn"][type="hidden"]');
                if (!cb || !hid) continue;
                const isOff = cb.classList && cb.classList.contains('off'); // off=제외 ON
                const need = ${want};
                if (isOff !== need){
                  const ev = new MouseEvent('click',{bubbles:true, cancelable:true, view:window});
                  cb.dispatchEvent(ev); cb.click && cb.click();
                  cb.dispatchEvent(new Event('change',{bubbles:true}));
                }
                return (cb.classList && cb.classList.contains('off')) ? "EXCLUDE_ON" : "EXCLUDE_OFF";
              }
              return "NO_CB";
            """.trimIndent())
            return js(script)
        }
        val excl = setExclude(excludeCheckedIn)
        uiLog("체크인 제외 상태: $excl")

        // 4) 조회 클릭
        val click = js(clickSelector("#btnSearch"))
        uiLog("검색 버튼 클릭=$click")

        // 5) 결과 안정화 대기
        val stabilized = waitForStableRows(minRows = 1, timeoutMs = 20_000, stableTicks = 4)
        if (stabilized == null || stabilized <= 0) {
            uiLog("✖ 결과 0건 또는 안정화 실패"); return@withContext emptyList()
        }

        // 6) 파싱
        val rows2D = parseRowsWithRetry(attempts = 5, delayMsBetween = 700)
        uiLog("파싱 결과 행=${rows2D.size}")

        rows2D.map { r ->
            PmsObj(
                A = r.getOrNull(0) ?: "",
                B = r.getOrNull(1) ?: "",
                C = r.getOrNull(2) ?: "",
                D = r.getOrNull(3) ?: "",
                E = r.getOrNull(4) ?: "",
                F = r.getOrNull(5) ?: "",
                G = r.getOrNull(6) ?: "",
                H = r.getOrNull(7) ?: "",
                I = r.getOrNull(8) ?: "",
                J = r.getOrNull(9) ?: "",
                K = r.getOrNull(10) ?: "",
                L = r.getOrNull(11) ?: "",
                M = r.getOrNull(12) ?: "",
                N = r.getOrNull(13) ?: "",
                O = r.getOrNull(14) ?: "대기중"
            )
        }
    }

    // ---------------- 상세 페이지 편집/저장 ----------------
    suspend fun openDetailByAcct(racno: String): Boolean = withContext(Dispatchers.Main) {
        for (rseq in 1..10) {
            loadUrl("https://82capsule.oapms.co.kr/kor/fo/reve/RoomReveFrm?racno=$racno&rseq=$rseq")
            val found = withContext(Dispatchers.Main) {
                val start = SystemClock.elapsedRealtime(); var ok = false
                while (SystemClock.elapsedRealtime() - start < 10_000) {
                    val v = js(buildForEachDoc(
                        "for(const d of docs){ if(d.querySelector('select[name=\"reve_tran_stau\"]')) return 'FOUND'; } return 'NONE';"
                    ))
                    if (v == "FOUND") { ok = true; break }
                    delay(200)
                }
                ok
            }
            if (found) return@withContext true
        }
        false
    }

    suspend fun changeRoom(newRoom: String): Boolean = withContext(Dispatchers.Main) {
        val click = js(clickSelector("button.reve_tran_room_search"))
        uiLog("room_search 버튼=$click")
        if (click != "CLICKED") return@withContext false

        val overlayOk = waitOverlayVisible(8_000)
        uiLog("overlay visible=$overlayOk")
        if (!overlayOk) return@withContext false

        val sel = selectRoomInOverlay(newRoom)
        uiLog("overlay select '$newRoom' → $sel")
        sel == "SELECTED"
    }

    suspend fun changeDates(cin: String, cout: String): Boolean = withContext(Dispatchers.Main) {
        val a = js(setValueWithEvents("input[name='reve_tran_adat']", cin))
        val b = js(setValueWithEvents("input[name='reve_tran_ddat']", cout))
        uiLog("changeDates: cin=$a, cout=$b")
        (a == "OK" || b == "OK")
    }

    suspend fun save(): Boolean = withContext(Dispatchers.Main) {
        val clicked = js(buildForEachDoc("""
          for (const d of docs){
            const b = d.querySelector('#btnSave'); if (!b) continue;
            b.removeAttribute && b.removeAttribute('disabled');
            const ev = new MouseEvent('click',{bubbles:true, cancelable:true, view:window});
            b.dispatchEvent(ev); b.click && b.click();
            const form = b.closest('form') || d.querySelector('form');
            if (form){ form.dispatchEvent(new Event('submit',{bubbles:true, cancelable:true})); form.submit && form.submit(); }
            return "CLICKED";
          }
          return "NO_BTN";
        """.trimIndent()))
        uiLog("save click=$clicked")
        if (clicked != "CLICKED") return@withContext false

        val done = js(buildForEachDoc("""
          (function(){
            const deadline = Date.now() + 8000;
            function ok(d){
              const txt = (d.body && d.body.innerText || '').toLowerCase();
              return txt.includes('저장') || txt.includes('완료') || txt.includes('성공');
            }
            return new Promise(resolve=>{
              const int = setInterval(()=>{
                for (const d of docs){ if (ok(d)) { clearInterval(int); resolve('DONE'); return; } }
                if (Date.now() > deadline){ clearInterval(int); resolve('TIMEOUT'); }
              }, 400);
            });
          })();
        """.trimIndent()))
        uiLog("save result=$done")
        (done == "DONE") || (clicked == "CLICKED")
    }

    // ---------------- 🔁 신규: 객실 스왑 ----------------
    /**
     * 만실 상황 스왑:
     * 1) 타깃 예약(racnoTarget)을 소스 방(sourceRoom)으로 이동(필요 시 타입 변경 + 확인 팝업 YES)
     * 2) 소스 예약(racnoSource)을 타깃 방(targetRoom)으로 이동(필요 시 타입 변경 + 확인 팝업 YES)
     *
     * @param sourceRoom  예) "E10"
     * @param sourceType  예) "MEN Domitory"
     * @param targetRoom  예) "E5"
     * @param targetType  예) "MEN Domitory"
     */
    suspend fun swapRooms(
        racnoSource: String,
        sourceRoom: String,
        sourceType: String,
        racnoTarget: String,
        targetRoom: String,
        targetType: String
    ): Boolean = withContext(Dispatchers.Main) {
        // 로그인 보장
        if (!login()) {
            uiLog("✖ 로그인 실패(스왑 중단)")
            return@withContext false
        }

        // 1) 타깃 → 소스방
        uiLog("스왑 1/2: 타깃($racnoTarget) → $sourceRoom ($sourceType)")
        if (!openDetailByAcct(racnoTarget)) {
            uiLog("✖ 스왑 1/2: 상세 열기 실패")
            return@withContext false
        }

        val type1 = ensureRoomType(sourceType)
        uiLog("스왑 1/2: 타입 정합성($sourceType) → $type1")
        clickPopupYesIfPresent(4_000)?.let { uiLog("스왑 1/2: 타입 변경 팝업 → $it") }

        val sel1Btn = js(clickSelector("button.reve_tran_room_search"))
        uiLog("스왑 1/2: 검색 버튼=$sel1Btn")
        if (sel1Btn != "CLICKED") return@withContext false
        if (!waitOverlayVisible(8_000)) {
            uiLog("✖ 스왑 1/2: overlay 안뜸"); return@withContext false
        }
        val pick1 = selectRoomInOverlay(sourceRoom)
        uiLog("스왑 1/2: overlay room pick '$sourceRoom' → $pick1")
        if (pick1 != "SELECTED") return@withContext false
        val saved1 = save()
        uiLog("스왑 1/2: 저장=$saved1")
        if (!saved1) return@withContext false

        // 2) 소스 → 타깃방
        uiLog("스왑 2/2: 소스($racnoSource) → $targetRoom ($targetType)")
        if (!openDetailByAcct(racnoSource)) {
            uiLog("✖ 스왑 2/2: 상세 열기 실패")
            return@withContext false
        }
        val type2 = ensureRoomType(targetType)
        uiLog("스왑 2/2: 타입 정합성($targetType) → $type2")
        clickPopupYesIfPresent(4_000)?.let { uiLog("스왑 2/2: 타입 변경 팝업 → $it") }

        val sel2Btn = js(clickSelector("button.reve_tran_room_search"))
        uiLog("스왑 2/2: 검색 버튼=$sel2Btn")
        if (sel2Btn != "CLICKED") return@withContext false
        if (!waitOverlayVisible(8_000)) {
            uiLog("✖ 스왑 2/2: overlay 안뜸"); return@withContext false
        }
        val pick2 = selectRoomInOverlay(targetRoom)
        uiLog("스왑 2/2: overlay room pick '$targetRoom' → $pick2")
        if (pick2 != "SELECTED") return@withContext false
        val saved2 = save()
        uiLog("스왑 2/2: 저장=$saved2")
        saved2
    }

    // ====== 내부 보조들(overlay/타입/팝업) ======

    private suspend fun waitOverlayVisible(timeoutMs: Long): Boolean = withContext(Dispatchers.Main) {
        val start = SystemClock.elapsedRealtime(); var ok = false
        while (SystemClock.elapsedRealtime() - start < timeoutMs) {
            val v = js(buildForEachDoc("""
              for (const d of docs){
                const list = d.querySelectorAll('div.overlay.ui-draggable');
                for (const el of list){ if (getComputedStyle(el).display !== 'none') return "FOUND"; }
              } return "NONE";
            """.trimIndent()))
            if (v == "FOUND") { ok = true; break }
            delay(150)
        }
        ok
    }

    private suspend fun selectRoomInOverlay(roomCode: String): String = withContext(Dispatchers.Main) {
        val script = buildForEachDoc("""
          function visibleOverlay(d){
            const list = d.querySelectorAll('div.overlay.ui-draggable');
            for (const el of list){ if (getComputedStyle(el).display !== 'none') return el; }
            return null;
          }
          for (const d of docs){
            const ov = visibleOverlay(d); if (!ov) continue;
            // 그리드 셀 안의 div[title="E5"]와 같이 일치하는 항목 클릭
            const cand = Array.from(ov.querySelectorAll('div[title]')).find(el => (el.getAttribute('title')||'').trim() === ${roomCode.quoteJs()});
            if (cand){
              const row = cand.closest('tr'); 
              if (row){
                const ev = new MouseEvent('click',{bubbles:true, cancelable:true, view:window});
                row.dispatchEvent(ev); row.click && row.click();
              } else {
                const ev = new MouseEvent('click',{bubbles:true, cancelable:true, view:window});
                cand.dispatchEvent(ev); cand.click && cand.click();
              }
              // 객실선택 버튼
              const btn = ov.querySelector('#btnSave, span#btnSave a, span#btnSave, a#btnSave');
              if (btn){
                const ev2 = new MouseEvent('click',{bubbles:true, cancelable:true, view:window});
                btn.dispatchEvent(ev2); btn.click && btn.click();
                return "SELECTED";
              }
            }
          }
          return "NOT_FOUND";
        """.trimIndent())
        js(script)
    }

    /** 타입 셀렉트가 있을 경우, 현재 타입과 다르면 원하는 타입으로 설정 */
    private suspend fun ensureRoomType(desiredType: String): String = withContext(Dispatchers.Main) {
        val script = buildForEachDoc("""
          for (const d of docs){
            const sel = d.querySelector('select[name="reve_tran_rtype"]');
            if (!sel) continue;
            const curTxt = (sel.options && sel.options[sel.selectedIndex] && sel.options[sel.selectedIndex].text || '').trim();
            if (curTxt === ${desiredType.quoteJs()}) return "MATCH";
            // 옵션 중 텍스트 일치 항목을 선택
            let idx = -1;
            for (let i=0;i<sel.options.length;i++){
              const t = (sel.options[i].text||'').trim();
              if (t === ${desiredType.quoteJs()}) { idx = i; break; }
            }
            if (idx >= 0){
              sel.selectedIndex = idx;
              sel.dispatchEvent(new Event('change',{bubbles:true}));
              return "SET_OK";
            } else {
              return "NO_OPTION";
            }
          }
          return "NO_SELECT";
        """.trimIndent())
        js(script)
    }

    /** w2ui 확인 팝업(Yes/No) 존재 시 Yes 클릭 */
    private suspend fun clickPopupYesIfPresent(timeoutMs: Long = 4000): String? = withContext(Dispatchers.Main) {
        val start = SystemClock.elapsedRealtime()
        while (SystemClock.elapsedRealtime() - start < timeoutMs) {
            val v = js(buildForEachDoc("""
              for (const d of docs){
                const pop = d.querySelector('#w2ui-popup');
                if (pop && getComputedStyle(pop).display !== 'none'){
                  const yes = pop.querySelector('button#Yes');
                  if (yes){
                    const ev = new MouseEvent('click',{bubbles:true, cancelable:true, view:window});
                    yes.dispatchEvent(ev); yes.click && yes.click();
                    return "YES_CLICKED";
                  }
                }
              }
              return "NO_POPUP";
            """.trimIndent()))
            if (v == "YES_CLICKED") return@withContext "YES_CLICKED"
            delay(150)
        }
        "TIMEOUT"
    }
}
