package io.github.papaya5rhw1984.flightarrival

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.papaya5rhw1984.flightarrival.ui.AppTheme
import io.github.papaya5rhw1984.flightarrival.ui.Brand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AppTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    FlightScreen()
                }
            }
        }
    }
}

/* ───────────────────────── 도메인 ─────────────────────────
 * 국토교통부(TAGO) 국내항공운항정보 — 출/도착 공항 + 날짜로 국내선 운항 조회.
 * 공항ID: NAARK** (광주=NAARKJJ, 제주=NAARKPC …)
 */
data class Airport(val id: String, val name: String)

// 전국 국내선 취항 공항 (NAARK + ICAO)
private val AIRPORTS = listOf(
    Airport("NAARKSS", "김포"), Airport("NAARKPC", "제주"), Airport("NAARKPK", "김해(부산)"),
    Airport("NAARKTN", "대구"), Airport("NAARKTU", "청주"), Airport("NAARKJJ", "광주"),
    Airport("NAARKJB", "무안"), Airport("NAARKJY", "여수"), Airport("NAARKPU", "울산"),
    Airport("NAARKNY", "양양"), Airport("NAARKTH", "포항(경주)"), Airport("NAARKJK", "군산"),
    Airport("NAARKNW", "원주"), Airport("NAARKPS", "사천"), Airport("NAARKSI", "인천")
)

private fun airportName(id: String) = AIRPORTS.firstOrNull { it.id == id }?.name ?: id
private fun airportIdByName(name: String): String? =
    AIRPORTS.firstOrNull { it.name == name }?.id

private fun searchAirports(q: String): List<Airport> {
    val s = q.trim()
    if (s.isBlank()) return emptyList()
    return AIRPORTS.filter { it.name.contains(s) }
        .sortedByDescending { it.name.startsWith(s) }
}

private data class FlightRow(
    val flightNo: String,   // 항공편명 vihicleId
    val airline: String,    // 항공사명
    val depNm: String,      // 출발공항
    val arrNm: String,      // 도착공항
    val depTime: String,    // 출발시각 yyyyMMddHHmm
    val arrTime: String,    // 도착시각
    val charge: Int         // 일반석 운임(원)
)

private sealed class FlightState {
    object Idle : FlightState()
    object Loading : FlightState()
    data class Empty(val message: String) : FlightState()
    data class Error(val message: String) : FlightState()
    data class Success(val dep: String, val arr: String, val date: String, val flights: List<FlightRow>, val sample: Boolean) : FlightState()
}

private val SAMPLE = listOf(
    FlightRow("OZ8141", "아시아나항공", "광주", "제주", "202012010820", "202012010905", 57900),
    FlightRow("KE1234", "대한항공", "광주", "제주", "202012010935", "202012011020", 59900)
)

/* ───────────────────────── 즐겨찾는 노선 / 최근 ───────────────────────── */
data class FavRoute(val depId: String, val depNm: String, val arrId: String, val arrNm: String)

object RouteStore {
    private const val PREF = "flightarrival"
    private const val KEY_FAV = "fav_routes"
    private const val KEY_RECENT = "recent_routes"
    private fun prefs(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    private fun parse(raw: String): List<FavRoute> =
        if (raw.isBlank()) emptyList()
        else raw.split(";").mapNotNull {
            val p = it.split("|"); if (p.size >= 4) FavRoute(p[0], p[1], p[2], p[3]) else null
        }

    private fun enc(list: List<FavRoute>) =
        list.joinToString(";") { "${it.depId}|${it.depNm}|${it.arrId}|${it.arrNm}" }

    fun loadFav(c: Context) = parse(prefs(c).getString(KEY_FAV, "") ?: "")

    fun toggleFav(c: Context, r: FavRoute): Boolean {
        val cur = loadFav(c).toMutableList()
        val idx = cur.indexOfFirst { it.depId == r.depId && it.arrId == r.arrId }
        val added: Boolean
        if (idx >= 0) { cur.removeAt(idx); added = false } else { cur.add(0, r); added = true }
        prefs(c).edit().putString(KEY_FAV, enc(cur.take(20))).apply()
        return added
    }

    fun loadRecent(c: Context) = parse(prefs(c).getString(KEY_RECENT, "") ?: "")

    fun addRecent(c: Context, r: FavRoute) {
        val cur = loadRecent(c).toMutableList()
        cur.removeAll { it.depId == r.depId && it.arrId == r.arrId }
        cur.add(0, r)
        prefs(c).edit().putString(KEY_RECENT, enc(cur.take(5))).apply()
    }
}

/* ───────────────────────── 포맷 ───────────────────────── */
private fun fmtHHmm(raw: String): String {
    val d = raw.filter { it.isDigit() }
    return if (d.length >= 12) d.substring(8, 10) + ":" + d.substring(10, 12) else raw
}

private fun durationText(dep: String, arr: String): String {
    return try {
        val d = dep.filter { it.isDigit() }; val a = arr.filter { it.isDigit() }
        if (d.length < 12 || a.length < 12) return ""
        val f = SimpleDateFormat("yyyyMMddHHmm", Locale.KOREA)
        val dt = f.parse(d.substring(0, 12))?.time ?: return ""
        val at = f.parse(a.substring(0, 12))?.time ?: return ""
        var min = ((at - dt) / 60000L).toInt()
        if (min < 0) min += 24 * 60
        val h = min / 60; val m = min % 60
        if (h > 0) "${h}시간 ${m}분" else "${m}분"
    } catch (e: Exception) { "" }
}

private fun dateLabel(cal: Calendar) = SimpleDateFormat("M/d(E)", Locale.KOREA).format(cal.time)
private fun yyyymmdd(cal: Calendar) = SimpleDateFormat("yyyyMMdd", Locale.KOREA).format(cal.time)
private fun fmtDateK(ymd: String) =
    if (ymd.length < 8) ymd else "${ymd.substring(4, 6).trimStart('0')}/${ymd.substring(6, 8).trimStart('0')}"

private fun airlineColor(nm: String): Color = when {
    nm.contains("대한") -> Color(0xFF0F4C92)
    nm.contains("아시아나") -> Color(0xFFC8102E)
    nm.contains("제주") -> Color(0xFFF36F21)
    nm.contains("진에어") -> Color(0xFF00857C)
    nm.contains("티웨이") -> Color(0xFFE3002B)
    nm.contains("에어부산") -> Color(0xFF00A0E2)
    nm.contains("에어서울") -> Color(0xFF31B4E8)
    nm.contains("이스타") -> Color(0xFFE2231A)
    else -> Brand.Flat
}

/* ───────────────────────── 네트워크 ─────────────────────────
 * https://apis.data.go.kr/1613000/DmstcFlightNvgInfo/GetFlightOpratInfoList
 *   depAirportId, arrAirportId, depPlandTime(YYYYMMDD), numOfRows, pageNo, _type=json
 */
private object FlightRepo {
    private const val BASE = "https://apis.data.go.kr/1613000/DmstcFlightNvgInfo/"

    private fun usingKey() =
        BuildConfig.FLIGHT_API_KEY.isNotBlank() && BuildConfig.FLIGHT_API_KEY != "sample"

    fun searchRoute(depId: String, arrId: String, ymd: String): FlightState {
        if (!usingKey()) {
            return FlightState.Success(airportName(depId), airportName(arrId), ymd, SAMPLE, sample = true)
        }
        val urlStr = BASE + "GetFlightOpratInfoList?serviceKey=" + BuildConfig.FLIGHT_API_KEY +
            "&depAirportId=" + depId + "&arrAirportId=" + arrId +
            "&depPlandTime=" + ymd + "&numOfRows=100&pageNo=1&_type=json"
        val text = httpGet(urlStr, 9000) ?: httpGet(urlStr, 13000)
            ?: return FlightState.Error("네트워크가 불안정해요. 잠시 후 다시 시도해주세요.")
        return parse(text, depId, arrId, ymd)
    }

    private fun httpGet(urlStr: String, timeout: Int): String? = try {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"; connectTimeout = timeout; readTimeout = timeout
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android) FlightArrival")
        }
        if (conn.responseCode == 200) conn.inputStream.bufferedReader().use { it.readText() }.also { conn.disconnect() }
        else { conn.disconnect(); null }
    } catch (e: Exception) { null }

    private fun parse(text: String, depId: String, arrId: String, ymd: String): FlightState {
        return try {
            val root = JSONObject(text.trim())
            val resp = root.optJSONObject("response")
                ?: return FlightState.Error("응답 형식 오류")
            val header = resp.optJSONObject("header")
            val rc = header?.optString("resultCode") ?: ""
            if (rc.isNotEmpty() && rc != "00") {
                val msg = header?.optString("resultMsg") ?: "오류"
                return FlightState.Error("API 오류: $msg ($rc)")
            }
            val body = resp.optJSONObject("body") ?: return FlightState.Empty("결과가 없어요.")
            val arr: JSONArray = when (val itemsAny = body.opt("items")) {
                is JSONObject -> when (val it = itemsAny.opt("item")) {
                    is JSONArray -> it
                    is JSONObject -> JSONArray().put(it)
                    else -> JSONArray()
                }
                is JSONArray -> itemsAny
                else -> JSONArray()
            }
            val out = ArrayList<FlightRow>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val no = o.optString("vihicleId").trim()
                if (no.isEmpty() || no == "null") continue
                out.add(
                    FlightRow(
                        flightNo = no,
                        airline = o.optString("airlineNm").trim(),
                        depNm = o.optString("depAirportNm").trim().ifEmpty { airportName(depId) },
                        arrNm = o.optString("arrAirportNm").trim().ifEmpty { airportName(arrId) },
                        depTime = o.optString("depPlandTime").trim(),
                        arrTime = o.optString("arrPlandTime").trim(),
                        charge = o.optString("economyCharge").filter { it.isDigit() }.toIntOrNull() ?: 0
                    )
                )
            }
            out.sortBy { it.depTime }
            if (out.isEmpty()) FlightState.Empty("이 날짜에 ${airportName(depId)}→${airportName(arrId)} 항공편이 없어요.\n날짜·노선을 바꿔보세요.")
            else FlightState.Success(airportName(depId), airportName(arrId), ymd, out, sample = false)
        } catch (e: Exception) {
            FlightState.Error("해석 중 오류가 났어요.")
        }
    }
}

/* ───────────────────────── 화면 ───────────────────────── */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FlightScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    var depQ by remember { mutableStateOf("") }
    var depSel by remember { mutableStateOf("") }
    var arrQ by remember { mutableStateOf("") }
    var arrSel by remember { mutableStateOf("") }
    var dateCal by remember { mutableStateOf(Calendar.getInstance()) }
    var state by remember { mutableStateOf<FlightState>(FlightState.Idle) }
    var loading by remember { mutableStateOf(false) }

    var favs by remember { mutableStateOf(RouteStore.loadFav(ctx)) }
    var recents by remember { mutableStateOf(RouteStore.loadRecent(ctx)) }
    var favOpen by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf<FavRoute?>(null) }

    fun doSearch(depId: String, depNm: String, arrId: String, arrNm: String) {
        if (loading) return
        searched = FavRoute(depId, depNm, arrId, arrNm)
        RouteStore.addRecent(ctx, searched!!); recents = RouteStore.loadRecent(ctx)
        loading = true; state = FlightState.Loading; focus.clearFocus()
        scope.launch {
            state = withContext(Dispatchers.IO) { FlightRepo.searchRoute(depId, arrId, yyyymmdd(dateCal)) }
            loading = false
        }
    }

    fun runSearch() {
        val depNm = depSel.ifBlank { depQ }.trim()
        val arrNm = arrSel.ifBlank { arrQ }.trim()
        val dId = airportIdByName(depNm)
        val aId = airportIdByName(arrNm)
        if (dId == null || aId == null) { state = FlightState.Empty("출발·도착 공항을 자동완성에서 골라주세요."); return }
        if (dId == aId) { state = FlightState.Empty("출발·도착 공항이 같아요."); return }
        doSearch(dId, depNm, aId, arrNm)
    }

    fun openFav(r: FavRoute) {
        depQ = r.depNm; depSel = r.depNm; arrQ = r.arrNm; arrSel = r.arrNm
        favOpen = false
        doSearch(r.depId, r.depNm, r.arrId, r.arrNm)
    }

    // 인천 국제선 오버레이
    var intlOpen by remember { mutableStateOf(false) }
    if (intlOpen) {
        IncheonIntlScreen(onBack = { intlOpen = false })
        return
    }

    Column(Modifier.fillMaxSize()) {
        // 헤더
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary)
                .padding(16.dp, 14.dp, 12.dp, 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("공항 출도착", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("국내선 노선 · 인천 국제선", color = Color.White.copy(alpha = 0.85f),
                    fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
            }
            Box(
                Modifier.background(Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
                    .clickable { intlOpen = true }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) { Text("🌏 국제선", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
        }

        // 입력
        Column(Modifier.fillMaxWidth().padding(12.dp, 10.dp, 12.dp, 4.dp)) {
            OutlinedTextField(
                value = depQ, onValueChange = { depQ = it; depSel = "" }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), placeholder = { Text("출발 공항 (예: 김포)") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() })
            )
            if (depSel.isBlank() && depQ.isNotBlank()) {
                Column(Modifier.fillMaxWidth().heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                    searchAirports(depQ).forEach { a ->
                        Text(a.name, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth()
                                .clickable { depQ = a.name; depSel = a.name; focus.clearFocus() }
                                .padding(vertical = 8.dp, horizontal = 8.dp))
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = arrQ, onValueChange = { arrQ = it; arrSel = "" }, singleLine = true,
                    modifier = Modifier.weight(1f), placeholder = { Text("도착 공항 (예: 제주)") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() })
                )
                Spacer(Modifier.width(6.dp))
                Box(
                    Modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                        .clickable {
                            val q = depQ; val s = depSel
                            depQ = arrQ; depSel = arrSel; arrQ = q; arrSel = s
                        }
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) { Text("⇅", fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (arrSel.isBlank() && arrQ.isNotBlank()) {
                Column(Modifier.fillMaxWidth().heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                    searchAirports(arrQ).forEach { a ->
                        Text(a.name, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth()
                                .clickable { arrQ = a.name; arrSel = a.name; focus.clearFocus() }
                                .padding(vertical = 8.dp, horizontal = 8.dp))
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // 날짜 + 조회
            Row(verticalAlignment = Alignment.CenterVertically) {
                val today = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                }
                Box(
                    Modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                        .clickable {
                            val c = dateCal.clone() as Calendar; c.add(Calendar.DAY_OF_MONTH, -1)
                            if (!c.before(today)) dateCal = c
                        }.padding(horizontal = 14.dp, vertical = 10.dp)
                ) { Text("◀", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Text(dateLabel(dateCal), fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                Box(
                    Modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                        .clickable { val c = dateCal.clone() as Calendar; c.add(Calendar.DAY_OF_MONTH, 1); dateCal = c }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) { Text("▶", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.background(MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
                        .clickable { runSearch() }.padding(horizontal = 20.dp, vertical = 11.dp)
                ) { Text("조회", color = Color.White, fontWeight = FontWeight.Bold) }
            }
        }

        // 최근 5
        if (recents.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp, 2.dp, 12.dp, 2.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("최근", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 6.dp))
                recents.forEach { r ->
                    Box(Modifier.padding(end = 8.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(50))
                        .clickable { openFav(r) }.padding(horizontal = 12.dp, vertical = 6.dp)) {
                        Text("${r.depNm}→${r.arrNm}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                    }
                }
            }
        }
        // 즐겨찾기
        if (favs.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(12.dp, 4.dp, 12.dp, 0.dp).clickable { favOpen = !favOpen }.padding(8.dp, 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("★", fontSize = 17.sp, color = Color(0xFFFFC107), modifier = Modifier.padding(end = 8.dp))
                Text("즐겨찾기", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Text(" ${favs.size}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Brand.AccentSoft, modifier = Modifier.weight(1f))
                Text(if (favOpen) "▴" else "▾", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (favOpen) {
                Column(Modifier.fillMaxWidth().heightIn(max = 150.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    favs.forEach { r ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("${r.depNm} → ${r.arrNm}", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f).clickable { openFav(r) }.padding(vertical = 8.dp))
                            Text("✕", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.clickable { RouteStore.toggleFav(ctx, r); favs = RouteStore.loadFav(ctx) }.padding(horizontal = 10.dp, vertical = 8.dp))
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        // 결과
        Box(Modifier.fillMaxSize()) {
            when (val s = state) {
                is FlightState.Idle -> CenterHint("출발·도착 공항을 고르고 조회를 누르세요.\n예: 김포 → 제주")
                is FlightState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
                is FlightState.Empty -> CenterHint(s.message)
                is FlightState.Error -> CenterHint(s.message)
                is FlightState.Success -> Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(16.dp, 0.dp, 12.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${s.dep} → ${s.arr} · ${fmtDateK(s.date)}" + if (s.sample) " (예시)" else "",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        searched?.let { sr ->
                            val isFav = favs.any { it.depId == sr.depId && it.arrId == sr.arrId }
                            Text(if (isFav) "★" else "☆", fontSize = 20.sp,
                                color = if (isFav) Color(0xFFFFC107) else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.clickable { RouteStore.toggleFav(ctx, sr); favs = RouteStore.loadFav(ctx) }.padding(horizontal = 6.dp))
                        }
                        Text("${s.flights.size}편", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                    if (s.sample) {
                        Box(Modifier.fillMaxWidth().padding(12.dp, 4.dp).background(Color(0xFF3A2F00), RoundedCornerShape(10.dp)).padding(12.dp, 8.dp)) {
                            Text("API 키 미설정 — 예시 데이터입니다. local.properties 의 FLIGHT_API_KEY 입력 시 실시간 운항정보가 표시됩니다.",
                                color = Color(0xFFFFD466), fontSize = 12.sp)
                        }
                    }
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp, 4.dp, 12.dp, 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(s.flights) { f -> FlightCard(f) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CenterHint(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
            fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}

@Composable
private fun FlightCard(f: FlightRow) {
    val badge = airlineColor(f.airline)
    Card(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.background(badge, RoundedCornerShape(8.dp)).padding(horizontal = 9.dp, vertical = 4.dp)) {
                    Text(f.airline.ifBlank { "항공" }, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Spacer(Modifier.width(8.dp))
                Text(f.flightNo, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.weight(1f))
                if (f.charge > 0) {
                    Text("%,d원".format(f.charge), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ApTime(f.depNm, fmtHHmm(f.depTime), "출발")
                Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("✈", color = badge, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    val dur = durationText(f.depTime, f.arrTime)
                    if (dur.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(dur, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
                ApTime(f.arrNm, fmtHHmm(f.arrTime), "도착", end = true)
            }
        }
    }
}

@Composable
private fun ApTime(airport: String, time: String, label: String, end: Boolean = false) {
    Column(horizontalAlignment = if (end) Alignment.End else Alignment.Start) {
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(airport, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(time, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    }
}
