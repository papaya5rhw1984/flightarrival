package io.github.papaya5rhw1984.flightarrival

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/* ───────────────────────── 인천 국제선(출발) — 인천공항공사 여객기 운항현황(다국어) ─────────────────────────
 * 서비스: StatusOfPassengerFlightsOdp / getPassengerDeparturesOdp
 * 응답: airline(항공사 한글), flightId(편명), scheduleDateTime/estimatedDateTime(HHMM),
 *       airport(도착지 한글명), airportCode(IATA), gatenumber(탑승구), remark(상태), terminalId
 */
private data class IntlFlight(
    val flightId: String, val airline: String, val dest: String, val destCode: String,
    val sched: String, val est: String, val gate: String, val remark: String, val terminal: String,
    val elapse: String
)

/** 목적지 카탈로그: 도시 한글 · IATA · 국가 (자동완성/국가필터용, 인천 주요 국제선) */
private data class Dest(val city: String, val iata: String, val country: String)

private val DESTS: List<Dest> = listOf(
    // 일본
    Dest("도쿄/나리타", "NRT", "일본"), Dest("도쿄/하네다", "HND", "일본"), Dest("오사카/간사이", "KIX", "일본"),
    Dest("후쿠오카", "FUK", "일본"), Dest("삿포로", "CTS", "일본"), Dest("나고야", "NGO", "일본"),
    Dest("오키나와", "OKA", "일본"), Dest("후쿠시마", "FKS", "일본"), Dest("다카마쓰", "TAK", "일본"),
    Dest("마쓰야마", "MYJ", "일본"), Dest("가고시마", "KOJ", "일본"), Dest("구마모토", "KMJ", "일본"),
    Dest("나가사키", "NGS", "일본"), Dest("오이타", "OIT", "일본"), Dest("미야자키", "KMI", "일본"),
    Dest("히로시마", "HIJ", "일본"), Dest("센다이", "SDJ", "일본"), Dest("니가타", "KIJ", "일본"),
    Dest("고마쓰", "KMQ", "일본"), Dest("오카야마", "OKJ", "일본"), Dest("기타큐슈", "KKJ", "일본"),
    Dest("이바라키", "IBR", "일본"), Dest("시즈오카", "FSZ", "일본"), Dest("아오모리", "AOJ", "일본"),
    // 중국
    Dest("베이징", "PEK", "중국"), Dest("상하이/푸동", "PVG", "중국"), Dest("상하이/홍차오", "SHA", "중국"),
    Dest("광저우", "CAN", "중국"), Dest("칭다오", "TAO", "중국"), Dest("선양", "SHE", "중국"),
    Dest("다롄", "DLC", "중국"), Dest("톈진", "TSN", "중국"), Dest("옌타이", "YNT", "중국"),
    Dest("옌지", "YNJ", "중국"), Dest("하얼빈", "HRB", "중국"), Dest("청두", "CTU", "중국"),
    Dest("충칭", "CKG", "중국"), Dest("시안", "XIY", "중국"), Dest("항저우", "HGH", "중국"),
    Dest("우한", "WUH", "중국"), Dest("난징", "NKG", "중국"), Dest("정저우", "CGO", "중국"),
    Dest("쿤밍", "KMG", "중국"), Dest("선전", "SZX", "중국"), Dest("샤먼", "XMN", "중국"),
    Dest("웨이하이", "WEH", "중국"), Dest("옌청", "YNZ", "중국"), Dest("단둥", "DDG", "중국"),
    // 대만/홍콩/마카오
    Dest("타이베이", "TPE", "대만"), Dest("가오슝", "KHH", "대만"), Dest("타이중", "RMQ", "대만"),
    Dest("홍콩", "HKG", "홍콩"), Dest("마카오", "MFM", "마카오"),
    // 동남아
    Dest("방콕/수완나폼", "BKK", "태국"), Dest("방콕/돈므앙", "DMK", "태국"), Dest("푸켓", "HKT", "태국"),
    Dest("치앙마이", "CNX", "태국"), Dest("하노이", "HAN", "베트남"), Dest("호찌민", "SGN", "베트남"),
    Dest("다낭", "DAD", "베트남"), Dest("나트랑", "CXR", "베트남"), Dest("푸꾸옥", "PQC", "베트남"),
    Dest("마닐라", "MNL", "필리핀"), Dest("세부", "CEB", "필리핀"), Dest("클락", "CRK", "필리핀"),
    Dest("싱가포르", "SIN", "싱가포르"), Dest("쿠알라룸푸르", "KUL", "말레이시아"), Dest("코타키나발루", "BKI", "말레이시아"),
    Dest("자카르타", "CGK", "인도네시아"), Dest("발리/덴파사르", "DPS", "인도네시아"),
    Dest("프놈펜", "PNH", "캄보디아"), Dest("시엠립", "REP", "캄보디아"), Dest("비엔티안", "VTE", "라오스"),
    Dest("양곤", "RGN", "미얀마"),
    // 괌/사이판/몽골/인도
    Dest("괌", "GUM", "괌"), Dest("사이판", "SPN", "사이판"), Dest("울란바토르", "ULN", "몽골"),
    Dest("델리", "DEL", "인도"), Dest("뭄바이", "BOM", "인도"),
    // 중동
    Dest("두바이", "DXB", "아랍에미리트"), Dest("아부다비", "AUH", "아랍에미리트"), Dest("도하", "DOH", "카타르"),
    Dest("이스탄불", "IST", "터키"),
    // 미주
    Dest("로스앤젤레스", "LAX", "미국"), Dest("뉴욕/존에프케네디", "JFK", "미국"), Dest("샌프란시스코", "SFO", "미국"),
    Dest("시애틀", "SEA", "미국"), Dest("시카고", "ORD", "미국"), Dest("애틀랜타", "ATL", "미국"),
    Dest("워싱턴", "IAD", "미국"), Dest("댈러스", "DFW", "미국"), Dest("라스베이거스", "LAS", "미국"),
    Dest("호놀룰루", "HNL", "미국"), Dest("밴쿠버", "YVR", "캐나다"), Dest("토론토", "YYZ", "캐나다"),
    // 유럽
    Dest("파리", "CDG", "프랑스"), Dest("런던/히드로", "LHR", "영국"), Dest("프랑크푸르트", "FRA", "독일"),
    Dest("뮌헨", "MUC", "독일"), Dest("암스테르담", "AMS", "네덜란드"), Dest("로마", "FCO", "이탈리아"),
    Dest("취리히", "ZRH", "스위스"), Dest("마드리드", "MAD", "스페인"), Dest("바르셀로나", "BCN", "스페인"),
    Dest("비엔나", "VIE", "오스트리아"), Dest("헬싱키", "HEL", "핀란드"), Dest("모스크바", "SVO", "러시아"),
    Dest("블라디보스토크", "VVO", "러시아"),
    // 오세아니아
    Dest("시드니", "SYD", "호주"), Dest("브리즈번", "BNE", "호주"), Dest("멜버른", "MEL", "호주")
)

/** 검색 선택 결과: 국가 전체 또는 특정 도시 (IATA 집합 + 도시명 집합으로 필터) */
private data class DestSel(val label: String, val iatas: Set<String>, val cityKeys: Set<String>)

private fun searchDest(q: String): List<DestSel> {
    val s = q.trim()
    if (s.isBlank()) return emptyList()
    val out = ArrayList<DestSel>()
    // 국가
    DESTS.map { it.country }.distinct().filter { it.contains(s) }.forEach { c ->
        val ds = DESTS.filter { it.country == c }
        out.add(DestSel("$c 전체", ds.map { it.iata }.toSet(), ds.map { it.city.substringBefore("/") }.toSet()))
    }
    // 도시
    DESTS.filter { it.city.contains(s) || it.iata.equals(s, true) }
        .groupBy { it.city.substringBefore("/") }
        .forEach { (cityKey, ds) ->
            out.add(DestSel("$cityKey (${ds.first().country})", ds.map { it.iata }.toSet(), setOf(cityKey)))
        }
    return out.take(20)
}

private object IncheonRepo {
    private const val BASE = "https://apis.data.go.kr/B551177/StatusOfPassengerFlightsOdp/"
    private fun usingKey() = BuildConfig.FLIGHT_API_KEY.isNotBlank() && BuildConfig.FLIGHT_API_KEY != "sample"

    /** 당일 인천 출발편 전체. 키없음/실패 시 null. */
    fun departures(): List<IntlFlight>? {
        if (!usingKey()) return null
        val url = BASE + "getPassengerDeparturesOdp?serviceKey=" + BuildConfig.FLIGHT_API_KEY +
            "&from_time=0000&to_time=2400&lang=K&type=json"
        val text = httpGet(url, 12000) ?: httpGet(url, 20000) ?: return null
        return try {
            val body = JSONObject(text).optJSONObject("response")?.optJSONObject("body") ?: return null
            val arr: JSONArray = when (val it = body.opt("items")) {
                is JSONObject -> when (val item = it.opt("item")) {
                    is JSONArray -> item
                    is JSONObject -> JSONArray().put(item)
                    else -> JSONArray()
                }
                is JSONArray -> it
                else -> JSONArray()
            }
            val out = ArrayList<IntlFlight>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val fid = o.optString("flightId").trim()
                if (fid.isEmpty() || fid == "null") continue
                out.add(
                    IntlFlight(
                        flightId = fid,
                        airline = o.optString("airline").trim(),
                        dest = o.optString("airport").trim(),
                        destCode = o.optString("airportCode").trim(),
                        sched = o.optString("scheduleDateTime").trim(),
                        est = o.optString("estimatedDateTime").trim(),
                        gate = o.optString("gatenumber").trim(),
                        remark = o.optString("remark").trim(),
                        terminal = o.optString("terminalId").trim(),
                        elapse = o.optString("elapsetime").trim()
                    )
                )
            }
            out.sortBy { it.sched }
            out
        } catch (e: Exception) { null }
    }

    private fun httpGet(urlStr: String, timeout: Int): String? = try {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"; connectTimeout = timeout; readTimeout = timeout
            setRequestProperty("Accept", "application/json")
        }
        if (conn.responseCode == 200) conn.inputStream.bufferedReader().use { it.readText() }.also { conn.disconnect() }
        else { conn.disconnect(); null }
    } catch (e: Exception) { null }
}

private fun hhmm(raw: String): String {
    val d = raw.filter { it.isDigit() }
    return if (d.length >= 4) d.substring(0, 2) + ":" + d.substring(2, 4) else raw
}

/** elapsetime(HHMM) → "9시간 37분". 빈 값/0이면 "" */
private fun durLabel(raw: String): String {
    val d = raw.filter { it.isDigit() }
    if (d.length < 3) return ""
    val mins = d.takeLast(2).toIntOrNull() ?: return ""
    val hours = d.dropLast(2).toIntOrNull() ?: return ""
    if (hours == 0 && mins == 0) return ""
    return if (hours > 0) "${hours}시간 ${mins}분" else "${mins}분"
}

private fun termLabel(t: String): String = when (t) {
    "P01" -> "제1터미널"; "P02" -> "탑승동"; "P03" -> "제2터미널"; else -> t
}

private fun intlRemarkColor(r: String): Color = when {
    r.contains("결항") || r.contains("취소") || r.contains("회항") -> Color(0xFFE0574D)
    r.contains("지연") -> Color(0xFFE0A53C)
    r.contains("탑승") || r.contains("마감") || r.contains("체크인") -> Color(0xFF6FD0FB)
    r.contains("출발") -> Color(0xFF2EB872)
    else -> Color(0xFF8A8F98)
}

/* ───────────────────────── 화면 ───────────────────────── */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IncheonIntlScreen(onBack: () -> Unit) {
    BackHandler { onBack() }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    var all by remember { mutableStateOf<List<IntlFlight>?>(null) }
    var loading by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var sel by remember { mutableStateOf<DestSel?>(null) }

    fun load() {
        if (loading) return
        loading = true; note = ""
        scope.launch {
            val res = withContext(Dispatchers.IO) { IncheonRepo.departures() }
            loading = false
            if (res == null) note = "인천 출발편을 불러오지 못했어요. (API 키/활용신청 확인, 잠시 후 다시)"
            else { all = res; if (res.isEmpty()) note = "지금 인천 출발편 데이터가 없어요." }
        }
    }

    LaunchedEffect(Unit) { load() }

    val shown: List<IntlFlight> = remember(all, sel) {
        val list = all ?: emptyList()
        val s = sel ?: return@remember list
        list.filter { f -> s.iatas.contains(f.destCode) || s.cityKeys.any { f.dest.contains(it) } }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary).padding(12.dp, 12.dp, 16.dp, 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("‹ 뒤로", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { onBack() }.padding(end = 12.dp))
            Column(Modifier.weight(1f)) {
                Text("인천 국제선 (출발)", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("목적지로 검색 — 예: 일본, 도쿄, 방콕", color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp)
            }
            Text(if (loading) "..." else "새로고침", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { load() })
        }

        Column(Modifier.fillMaxWidth().padding(12.dp, 10.dp, 12.dp, 4.dp)) {
            OutlinedTextField(
                value = query, onValueChange = { query = it; sel = null }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), placeholder = { Text("목적지 (나라/도시) 입력") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() })
            )
            if (sel == null && query.isNotBlank()) {
                val results = searchDest(query)
                Column(Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                    if (results.isEmpty()) {
                        Text("목록에 없는 목적지예요. 도시명을 바꿔보세요.", fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
                    }
                    results.forEach { r ->
                        Text(r.label, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth()
                                .clickable { sel = r; query = r.label; focus.clearFocus() }
                                .padding(vertical = 9.dp, horizontal = 8.dp))
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        Box(Modifier.fillMaxSize()) {
            when {
                loading && all == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
                note.isNotBlank() && all == null -> Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                    Text(note, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
                        modifier = Modifier, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                sel == null -> Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                    Text("나라나 도시를 검색해서 골라주세요.\n예: '일본' → 도쿄·오사카·후쿠오카행",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                shown.isEmpty() -> Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                    Text("오늘 그 목적지로 가는 인천 출발편이 없어요.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                }
                else -> Column(Modifier.fillMaxSize()) {
                    Text("${sel!!.label} · ${shown.size}편", fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(16.dp, 0.dp, 16.dp, 4.dp))
                    LazyColumn(
                        Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp, 4.dp, 12.dp, 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) { items(shown) { f -> IntlCard(f) } }
                }
            }
        }
    }
}

@Composable
private fun IntlCard(f: IntlFlight) {
    Card(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(f.flightId, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.width(8.dp))
                Text(f.airline, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                if (f.remark.isNotBlank()) {
                    Box(Modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(50)).padding(horizontal = 9.dp, vertical = 3.dp)) {
                        Text(f.remark, color = intlRemarkColor(f.remark), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("✈ ${f.dest}", fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Column(horizontalAlignment = Alignment.End) {
                    Text(hhmm(f.sched), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    val e = hhmm(f.est)
                    if (f.est.isNotBlank() && e != hhmm(f.sched)) {
                        Text("변경 $e", fontSize = 11.sp, color = Color(0xFFE0A53C), fontWeight = FontWeight.Medium)
                    }
                }
            }
            val dur = durLabel(f.elapse)
            val sub = listOfNotNull(
                dur.takeIf { it.isNotBlank() }?.let { "✈ $it 소요" },
                f.terminal.takeIf { it.isNotBlank() }?.let { termLabel(it) },
                f.gate.takeIf { it.isNotBlank() }?.let { "탑승구 $it" }
            )
            if (sub.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(sub.joinToString(" · "), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
