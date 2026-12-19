package com.tongxunlu.shengsheng

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.ArrayDeque
import java.util.Locale
import kotlin.random.Random

data class TimeRange(val startEpochMs: Long, val endEpochMs: Long) {
    companion object {
        fun parse(start: String, end: String, zone: ZoneId = ZoneId.systemDefault()): TimeRange {
            val first = LocalDate.parse(start.trim())
            val last = LocalDate.parse(end.trim())
            require(first.year in 1970..9999 && last.year in 1970..9999 && first <= last)
            val from = first.atStartOfDay(zone).toInstant().toEpochMilli()
            val until = last.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            require(from < until)
            return TimeRange(from, until - 1)
        }
    }
}

private val dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT)
fun formatTimestamp(epochMs: Long): String =
    Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(dateFormatter)

data class Person(val name: String, val phone: String, val note: String, val company: String, val title: String, val city: String, val group: String, val starred: Boolean)
data class SmsRow(val name: String, val phone: String, val direction: String, val epochMs: Long, val body: String)
data class CallRow(val name: String, val phone: String, val type: String, val epochMs: Long, val durationSeconds: Int)
data class ServiceSender(val phone: String, val name: String, val templates: List<String>, val category: String)

object Generator {
    private val familyNames = listOf(
        "爸爸", "妈妈", "爷爷", "奶奶", "外公", "外婆",
        "大伯", "二伯", "三叔", "四叔", "小叔", "大姑", "二姑", "小姑",
        "舅舅", "大舅", "二舅", "小舅", "姨妈", "大姨", "二姨", "小姨",
        "哥哥", "姐姐", "弟弟", "妹妹", "嫂子", "姐夫", "堂哥", "堂姐",
        "表哥", "表姐", "表弟", "表妹"
    )
    private val surnames = listOf("王", "李", "张", "刘", "陈", "杨", "赵", "黄", "周", "吴", "徐", "孙", "胡", "朱", "高", "林", "何", "郭", "马", "罗")
    private val givenNames = listOf("小明", "小红", "志强", "佳宁", "宇航", "雨桐", "晨曦", "文博", "欣怡", "子轩", "海燕", "建国", "思源", "浩然", "嘉豪", "思雨", "俊杰", "雅雯", "安琪", "子涵")
    private val groups = listOf("家人", "同事", "客户", "朋友", "同学", "社区", "合作伙伴")
    private val tags = listOf("重要联系人", "工作往来", "老同学", "客户", "家人", "供应商", "物业", "快递")
    private val phonePrefixes = listOf("130", "131", "132", "133", "135", "136", "137", "138", "139", "150", "151", "152", "155", "156", "157", "158", "159", "166", "170", "171", "172", "173", "175", "176", "177", "178", "180", "181", "182", "183", "185", "186", "187", "188", "190", "191", "193", "195", "196", "197", "198", "199")
    private val localPhoneSegments = listOf(
        listOf("1380013", "1380014", "1380015", "1592108", "1592109"),
        listOf("1366172", "1366173", "1500048", "1500049", "1820176"),
        listOf("1392387", "1392388", "1581442", "1581443", "1882461"),
        listOf("1371005", "1371006", "1562607", "1562608", "1892224"),
        listOf("1380801", "1380802", "1582814", "1582815", "1878193"),
        listOf("1397126", "1397127", "1592721", "1592722", "1887114")
    )
    private val companies = listOf("星海科技", "云途网络", "乐城商贸", "远华实业", "安和物流", "晨光传媒", "嘉禾教育")
    private val jobTitles = listOf("销售经理", "项目专员", "运营专员", "设计师", "行政", "产品经理", "客服", "采购")
    private val cities = listOf("上海", "北京", "广州", "深圳", "杭州", "成都", "武汉", "西安", "苏州")
    private val socialAliases = listOf("小雨", "阿杰", "阿明", "小安", "可可", "老周", "十七", "小岚")
    private val familySms = listOf(
        "到家了吗，路上注意安全。",
        "晚上回来吃饭吗？",
        "记得给家里打个电话。",
        "今天天气有点凉，别穿太少。",
        "回来的时候顺路买瓶酱油。",
        "下班了吗，别忙太晚。",
        "中午吃饭了吗？",
        "奶奶问你这周回不回来。",
        "家里水果快没了，回来带点。",
        "你到单位了给我回个消息。",
        "晚上记得早点休息。",
        "明天回家吃饭，别忘了。"
    )
    private val fatherSms = listOf(
        "下班了就早点回去，别在外面磨蹭太晚",
        "路上开车慢点，到了给我回个消息",
        "工作忙归忙，食饭还是要按时吃",
        "有事就跟家里说，别什么都自己扛着",
        "周末要是不忙，就回家吃个饭",
        "这两天降温，外套记得穿上"
    )
    private val motherSms = listOf(
        "今天中午好好吃饭了没",
        "晚上别老点外卖，有空就自己弄点热乎的",
        "到单位了记得给我回个信息",
        "天冷了多穿一件，别总说不冷",
        "要是太累了就早点睡，别熬夜",
        "家里炖了你爱吃的，有空就回来"
    )
    private val grandparentSms = listOf(
        "孩子，最近忙不忙啊",
        "有空就回家看看，你爷爷奶奶想你了",
        "天冷了，出门要多穿衣服",
        "吃饭要规律，别饿着自己",
        "下次回来提前说一声，给你做好吃的"
    )
    private val uncleAuntSms = listOf(
        "最近工作还顺利吧",
        "有什么事就跟家里说，别一个人扛着",
        "路过家里记得来坐坐",
        "你妈说你最近挺忙，别太累了",
        "节假日要是回来，提前说一下"
    )
    private val siblingSms = listOf(
        "今天在忙啥呢",
        "晚上有空一起吃个饭",
        "到家了说一声，别又不回信息",
        "妈刚才还问你呢",
        "有没有什么要我帮你带的"
    )
    private val youngerFamilySms = listOf(
        "哥，你什么时候回来",
        "姐，我想吃你上次带的那个",
        "你要是周末回来，记得叫我",
        "家里都在，就差你了",
        "下次回来陪我待会儿"
    )
    private val colleagueSms = listOf("今天的会议提前半小时。", "资料我已经发你了，记得看一下。", "明天下午方便通个电话吗？", "方便的时候回我一下进度。", "客户那边确认了，按新版来。")
    private val clientSms = listOf("报价我稍后发给您。", "记得把开票信息发我一下。", "合同版本已更新，您看下有时间确认。", "明天上午我们可以再对一下需求。")
    private val loverSms = listOf("今晚一起吃饭吗？", "我已经到楼下了，你慢慢下来就行。", "想你了，下班给我发消息。", "今天别太晚睡，记得吃饭。")
    private val serviceSms = listOf(
        ServiceSender("10086", "中国移动", listOf("尊敬的客户，您本月已使用流量 12.6GB，剩余流量 7.4GB。", "您的套餐将在 3 天后自动续订，如需变更请回复 CX。"), "carrier"),
        ServiceSender("10010", "中国联通", listOf("温馨提醒：您本月语音已使用 86 分钟，剩余 214 分钟。", "尊敬的用户，您的账单已出，本期应缴金额 89.00 元。"), "carrier"),
        ServiceSender("10000", "中国电信", listOf("您订购的业务已生效，详情请登录电信营业厅查询。", "提醒：您当前宽带账单已出，请及时缴费。"), "carrier"),
        ServiceSender("95588", "工商银行", listOf("您尾号 281 储蓄卡收入人民币 2850.00 元，余额 18420.21 元。", "验证码 462188，您正在进行手机银行登录，5 分钟内有效。"), "bank"),
        ServiceSender("95533", "建设银行", listOf("您账户尾号 024 于 09:21 收入人民币 200.00 元。", "验证码 781624，您正在进行支付认证，切勿泄露给他人。"), "bank"),
        ServiceSender("95555", "招商银行", listOf("您尾号 432 账户消费 36.00 元，可用余额 9821.44 元。", "验证码 353921，您正在修改登录密码。"), "bank"),
        ServiceSender("95599", "农业银行", listOf("您尾号 6721 账户于 10:18 收入人民币 1800.00 元，余额 22341.18 元。", "验证码 628431，您正在进行掌银登录，5 分钟内有效。"), "bank"),
        ServiceSender("95566", "中国银行", listOf("您尾号 5032 信用卡于 14:36 消费 128.00 元，如非本人操作请致电客服。", "验证码 904522，您正在进行账户安全验证。"), "bank"),
        ServiceSender("106980095558", "京东金融", listOf("验证码 441902，您正在登录京东金融，请勿泄露。", "您的白条本期应还 268.00 元，请于还款日前处理。"), "verification"),
        ServiceSender("106905001234", "拼多多", listOf("验证码 318625，您正在登录拼多多，10 分钟内有效。", "您的订单已发货，点击查看物流详情。"), "verification"),
        ServiceSender("106900987654", "顺丰速运", listOf("您的快件已由快递员揽收，预计今日 18:00 前送达。", "您有一件快递已放入丰巢，取件码 4621。"), "logistics"),
        ServiceSender("106901234567", "淘宝", listOf("验证码 530814，您正在进行登录验证。", "您关注的商品已降价，点击即可查看。"), "verification"),
        ServiceSender("106912345678", "美团外卖", listOf("验证码 771245，您正在绑定手机号，请勿泄露。", "您的订单已由骑手取餐，预计 12 分钟后送达。"), "app"),
        ServiceSender("106923456789", "滴滴出行", listOf("验证码 246813，您正在登录滴滴，5 分钟内有效。", "您呼叫的车辆还有 3 分钟抵达，请在上车点等候。"), "app"),
        ServiceSender("106934567890", "中通快递", listOf("您的快件已签收，如非本人签收请及时联系派送员。", "您的快件已到达站点，预计今日派送。"), "logistics"),
        ServiceSender("106903290212", "支付宝", listOf("验证码 381624，您正在登录支付宝，工作人员不会向您索取。", "您的收款到账 168.00 元，点击查看详情。"), "verification"),
        ServiceSender("106907005511", "微信支付", listOf("微信支付收款 58.00 元。", "验证码 562914，5 分钟内有效，请勿泄露。"), "verification"),
        ServiceSender("12306", "铁路12306", listOf("您购买的 G1234 次列车将于明日 08:40 从虹桥站发车，请提前到站。", "改签成功：您已改签至 D2281 次，座位 05 车 2A。"), "travel"),
        ServiceSender("京东", "京东", listOf("验证码 220541，您正在登录京东，5 分钟内有效。", "您购买的商品已发货，点击查看物流详情。"), "app"),
        ServiceSender("菜鸟", "菜鸟驿站", listOf("您的包裹已到驿站，请凭取件码 4821 尽快领取。", "您有 1 个包裹正在派送，预计今天 18:00 前送达。"), "logistics"),
        ServiceSender("美团", "美团", listOf("验证码 902341，您正在登录美团，切勿泄露。", "您的外卖订单已由骑手取餐，预计 12 分钟后送达。"), "app"),
        ServiceSender("抖音", "抖音", listOf("验证码 634210，您正在登录抖音，5 分钟内有效。", "您关注的主播已开播，点击查看。"), "app")
    )
    private val servicePools = serviceSms.groupBy { it.category }

    fun contacts(count: Int, seed: Long = Random.nextLong()): List<Person> {
        require(count in 1..5000)
        val rng = Random(seed)
        val usedPhones = mutableSetOf<String>()
        val usedNames = mutableMapOf<String, Int>()
        val remainingFamilyNames = familyNames.toMutableList()
        val familySegments = localPhoneSegments.random(rng)
        val remoteFamilySegments = localPhoneSegments.filter { it != familySegments }.flatten().shuffled(rng)
        var remoteFamilyQuota = rng.nextInt(1, 3)
        var familyIndex = 0
        return (1..count).map { index ->
            val company = companies.random(rng)
            val title = jobTitles.random(rng)
            val city = cities.random(rng)
            val group = when {
                index < 8 -> "家人"
                index < 25 -> "同事"
                index < 40 -> "客户"
                else -> groups.random(rng)
            }
            val phone = if (group == "家人") {
                familyIndex += 1
                val shouldUseRemoteSegment = remoteFamilyQuota > 0 && familyIndex > 2 && rng.nextInt(100) < 28
                if (shouldUseRemoteSegment) {
                    remoteFamilyQuota -= 1
                    generateUniquePhone(rng, usedPhones, remoteFamilySegments)
                } else {
                    generateUniquePhone(rng, usedPhones, familySegments)
                }
            } else {
                generateUniquePhone(rng, usedPhones)
            }
            val tag = if (index <= minOf(count, 30)) "最近联系" else tags.random(rng)
            val name = if (group == "家人" && remainingFamilyNames.isNotEmpty()) {
                remainingFamilyNames.removeAt(0)
            } else {
                val baseName = surnames.random(rng) + givenNames.random(rng)
                val dupIndex = (usedNames[baseName] ?: 0) + 1
                usedNames[baseName] = dupIndex
                if (dupIndex == 1) baseName else "$baseName$dupIndex"
            }
            val note = if (group == "家人") {
                "家人 / $city"
            } else if (group == "朋友" || group == "同学") {
                "微信名：${socialAliases.random(rng)} / $city"
            } else if (group == "社区") {
                "小区 / $city"
            } else {
                "标签：$tag，分组：$group，城市：$city，职位：$title"
            }
            val personCompany = if (group == "家人") "" else company
            val personTitle = if (group == "家人") "" else title
            Person(name, phone, note, personCompany, personTitle, city, group, index < 12 || group == "家人")
        }
    }

    fun smsRows(people: List<Person>, count: Int, startEpochMs: Long, endEpochMs: Long, style: String): List<SmsRow> {
        require(count in 0..5000 && startEpochMs <= endEpochMs)
        if (people.isEmpty() || count == 0) return emptyList()
        val normalizedStyle = style.trim().ifBlank { "混合" }
        val familyPeople = people.filter { it.group == "家人" }
        val styledPeople = when (normalizedStyle) {
            "混合" -> emptyList()
            "情侣" -> people.filter { it.group != "家人" }.take(1)
            else -> people.filter { it.group == normalizedStyle }
        }
        require(normalizedStyle == "混合" || styledPeople.isNotEmpty()) { "本批没有适合该风格的联系人，请增加人数或选择混合。" }
        val frequentPeople = (familyPeople + people.take(maxOf(12, people.size / 5))).distinctBy { it.phone }.ifEmpty { people }
        val templatePool = when {
            normalizedStyle.contains("家人") -> familySms
            normalizedStyle.contains("同事") -> colleagueSms
            normalizedStyle.contains("客户") -> clientSms
            normalizedStyle.contains("情侣") -> loverSms
            else -> familySms + colleagueSms + clientSms + loverSms
        }
        val recentBodies = ArrayDeque<String>()
        val phoneAnchorEpoch = mutableMapOf<String, Long>()

        val rows = mutableListOf<SmsRow>()
        while (rows.size < count) {
            val index = rows.size
            val useService = normalizedStyle == "混合" && Random.nextInt(100) < 62
            if (useService) {
                val sender = pickServiceSender(servicePools)
                val epoch = randomEpoch(startEpochMs, endEpochMs, false)
                rows += SmsRow(sender.name, sender.phone, "inbox", epoch, renderServiceMessage(sender, pickLessRepeated(sender.templates, recentBodies)))
            } else {
                val person = when {
                    styledPeople.isNotEmpty() -> styledPeople.random()
                    familyPeople.isNotEmpty() && Random.nextInt(100) < 32 -> familyPeople.random()
                    index < frequentPeople.size -> frequentPeople[index % frequentPeople.size]
                    Random.nextInt(100) < 72 -> frequentPeople.random()
                    else -> people.random()
                }
                val direction = if (Random.nextInt(100) < 60) "inbox" else "sent"
                val baseEpoch = anchoredSmsEpoch(person, phoneAnchorEpoch, startEpochMs, endEpochMs)
                val burstSize = when {
                    person.group == "家人" && Random.nextInt(100) < 46 -> Random.nextInt(2, 5)
                    person.group != "家人" && Random.nextInt(100) < 24 -> Random.nextInt(2, 4)
                    else -> 1
                }
                val pool = if (normalizedStyle != "混合") templatePool else when (person.group) {
                    "同事" -> colleagueSms
                    "客户" -> clientSms
                    else -> templatePool
                }
                val firstBody = buildRealisticSmsBody(person, direction, pool)
                rows += SmsRow(person.name, person.phone, direction, baseEpoch, firstBody)
                var previousDirection = direction
                var previousEpoch = baseEpoch
                repeat(burstSize - 1) {
                    if (rows.size >= count) return@repeat
                    previousDirection = if (Random.nextInt(100) < 68) flipDirection(previousDirection) else previousDirection
                    previousEpoch = nextEpochInRange(previousEpoch, endEpochMs, 2L * 60_000L, 90L * 60_000L)
                    val body = buildFollowUpSmsBody(person, previousDirection, pool)
                    rows += SmsRow(person.name, person.phone, previousDirection, previousEpoch, body)
                }
            }
        }
        return rows.sortedByDescending { it.epochMs }
    }

    fun callRows(people: List<Person>, count: Int, startEpochMs: Long, endEpochMs: Long): List<CallRow> {
        require(count in 0..5000 && startEpochMs <= endEpochMs)
        if (people.isEmpty() || count == 0) return emptyList()
        val weightedContacts = people.flatMap { person ->
            val weight = when (person.group) {
                "家人" -> 12
                "同事" -> 7
                "客户" -> 5
                "朋友", "同学" -> 4
                else -> 3
            }
            List(weight) { person }
        }
        val repeatedSourceAnchors = mutableMapOf<String, Long>()
        val repeated = mutableListOf<Person>()
        val rows = mutableListOf<CallRow>()
        while (rows.size < count) {
            val source = if (repeated.isNotEmpty() && Random.nextInt(100) < 26) repeated.random() else weightedContacts.random()
            val type = when (source.group) {
                "家人" -> listOf("incoming", "incoming", "outgoing").random()
                "同事", "客户" -> listOf("incoming", "outgoing", "outgoing", "missed").random()
                else -> listOf("incoming", "outgoing", "missed").random()
            }
            val duration = when (type) {
                "missed" -> 0
                "incoming" -> Random.nextInt(12, 2200)
                else -> Random.nextInt(10, 1800)
            }
            val preferredHours = when (source.group) {
                "家人" -> listOf(7, 8, 12, 18, 19, 20, 21)
                "同事", "客户" -> listOf(9, 10, 11, 14, 15, 16, 17, 18)
                else -> emptyList()
            }
            val anchor = repeatedSourceAnchors[source.phone]
            val baseEpoch = if (anchor != null && Random.nextInt(100) < 34) {
                nextEpochNearHours(anchor, endEpochMs, preferredHours)
            } else {
                randomEpochWithHourBias(startEpochMs, endEpochMs, preferredHours)
            }
            if (Random.nextInt(100) < 38) {
                if (anchor == null) repeated.add(source)
                repeatedSourceAnchors[source.phone] = baseEpoch
            }
            rows += CallRow(source.name, source.phone, type, baseEpoch, duration)
            if (rows.size < count) {
                val chainType = when {
                    type == "missed" && Random.nextInt(100) < 58 -> "outgoing"
                    Random.nextInt(100) < 18 -> listOf("incoming", "outgoing").random()
                    else -> null
                }
                if (chainType != null) {
                    val followEpoch = nextEpochInRange(baseEpoch, endEpochMs, 3L * 60_000L, 45L * 60_000L)
                    val followDuration = when (chainType) {
                        "incoming" -> Random.nextInt(8, 1200)
                        else -> Random.nextInt(8, 900)
                    }
                    rows += CallRow(source.name, source.phone, chainType, followEpoch, followDuration)
                }
            }
        }
        return rows.sortedByDescending { it.epochMs }
    }

    private fun generateUniquePhone(
        rng: Random, used: MutableSet<String>, segments: List<String> = phonePrefixes
    ): String {
        val width = 11 - segments.first().length
        val limit = if (width == 4) 10_000 else 100_000_000
        val prefix = segments.random(rng)
        val start = rng.nextInt(limit)
        // At most 5000 contacts, even the smallest segment contains 10000 numbers.
        for (offset in 0..used.size) {
            val phone = prefix + ((start + offset) % limit).toString().padStart(width, '0')
            if (used.add(phone)) return phone
        }
        error("号码段已满")
    }

    private fun buildRealisticSmsBody(person: Person, direction: String, templatePool: List<String>): String {
        val suffix = listOf("", "", "，收到回我", "，晚点聊", "，辛苦了", "，谢谢", "，有空回电").random()
        return when {
            direction == "sent" && person.group == "客户" -> "${templatePool.random()}${person.company}$suffix"
            person.group == "家人" -> buildFamilySmsBody(person, direction)
            direction == "inbox" && person.group == "朋友" -> "${listOf("在吗？", "嗨，", "").random()}${templatePool.random()}"
            else -> "${templatePool.random()}$suffix"
        }
    }

    private fun buildFollowUpSmsBody(person: Person, direction: String, templatePool: List<String>): String {
        return when {
            person.group == "家人" && direction == "sent" -> listOf(
                "我知道了",
                "好，你别担心",
                "我晚点回你",
                "稍后给你打电话"
            ).random()
            person.group == "家人" -> listOf(
                "那你忙完了记得回个信",
                "别老熬夜",
                "有空就回家看看",
                "我就是提醒你一下"
            ).random()
            direction == "sent" -> listOf(
                "行，我等会儿处理",
                "收到",
                "晚点回你",
                "好的，我知道了"
            ).random()
            else -> listOf(
                templatePool.random(),
                "在吗，看到回一下",
                "你那边方便的时候回我",
                "这个事情别忘了"
            ).random()
        }
    }

    private fun buildFamilySmsBody(person: Person, direction: String): String {
        val relation = detectFamilyRelation(person.name)
        val inboxPrefix = if (Random.nextBoolean()) "${person.name}：" else ""
        val sentPrefix = when (relation) {
            FamilyRelation.FATHER -> listOf("知道了爸", "我晚点就回", "放心吧，我这边没事").random()
            FamilyRelation.MOTHER -> listOf("知道了妈", "我吃过了，你别惦记", "我等会儿就休息").random()
            FamilyRelation.GRANDPARENT -> listOf("好的", "我这两天回去看你们", "你们注意身体").random()
            FamilyRelation.ELDER_RELATIVE -> listOf("好嘞", "有空我就过去", "我记住了").random()
            FamilyRelation.SIBLING -> listOf("行", "等我下班", "晚点聊").random()
            FamilyRelation.YOUNGER_RELATIVE -> listOf("知道了", "下次回来给你带", "到时候叫你").random()
            FamilyRelation.COUSIN -> listOf("行啊", "回头说", "有空一起").random()
            FamilyRelation.OTHER -> listOf("好的", "我知道了", "晚点联系").random()
        }
        val familySuffix = when (relation) {
            FamilyRelation.FATHER -> listOf("", "，你也别太晚睡", "，明天我再给你打电话").random()
            FamilyRelation.MOTHER -> listOf("", "，你也赶紧吃饭", "，别总担心我").random()
            FamilyRelation.GRANDPARENT -> listOf("", "，过两天我给你打电话", "，你们照顾好自己").random()
            FamilyRelation.ELDER_RELATIVE -> listOf("", "，谢谢惦记", "，我这边都挺好").random()
            FamilyRelation.SIBLING, FamilyRelation.YOUNGER_RELATIVE, FamilyRelation.COUSIN -> listOf("", "，到时候再说", "，别催我").random()
            FamilyRelation.OTHER -> listOf("", "，我晚点回你").random()
        }
        val incomingBody = familyTemplateFor(person).random()
        return if (direction == "inbox") {
            "$inboxPrefix$incomingBody"
        } else {
            "$sentPrefix$familySuffix"
        }
    }

    private fun familyTemplateFor(person: Person): List<String> {
        return when (detectFamilyRelation(person.name)) {
            FamilyRelation.FATHER -> fatherSms
            FamilyRelation.MOTHER -> motherSms
            FamilyRelation.GRANDPARENT -> grandparentSms
            FamilyRelation.ELDER_RELATIVE -> uncleAuntSms
            FamilyRelation.SIBLING -> siblingSms
            FamilyRelation.YOUNGER_RELATIVE -> youngerFamilySms
            FamilyRelation.COUSIN -> siblingSms + youngerFamilySms
            FamilyRelation.OTHER -> familySms
        }
    }

    private fun detectFamilyRelation(name: String): FamilyRelation {
        return when {
            listOf("爸爸", "老爸").any { name.contains(it) } -> FamilyRelation.FATHER
            listOf("妈妈", "老妈").any { name.contains(it) } -> FamilyRelation.MOTHER
            listOf("爷爷", "奶奶", "外公", "外婆").any { name.contains(it) } -> FamilyRelation.GRANDPARENT
            listOf("伯", "叔", "姑", "舅", "姨").any { name.contains(it) } -> FamilyRelation.ELDER_RELATIVE
            listOf("哥哥", "姐姐").any { name.contains(it) } -> FamilyRelation.SIBLING
            listOf("弟弟", "妹妹", "嫂子", "姐夫").any { name.contains(it) } -> FamilyRelation.YOUNGER_RELATIVE
            listOf("堂", "表").any { name.contains(it) } -> FamilyRelation.COUSIN
            else -> FamilyRelation.OTHER
        }
    }

    private enum class FamilyRelation {
        FATHER,
        MOTHER,
        GRANDPARENT,
        ELDER_RELATIVE,
        SIBLING,
        YOUNGER_RELATIVE,
        COUSIN,
        OTHER
    }

    private fun pickLessRepeated(options: List<String>, recentBodies: ArrayDeque<String>): String {
        val choice = options.shuffled().firstOrNull { it !in recentBodies } ?: options.random()
        recentBodies.addLast(choice)
        if (recentBodies.size > 12) recentBodies.removeFirst()
        return choice
    }

    private fun flipDirection(direction: String): String {
        return if (direction == "inbox") "sent" else "inbox"
    }

    private fun pickServiceSender(servicePools: Map<String, List<ServiceSender>>): ServiceSender {
        val category = weightedPick(
            listOf(
                "verification" to 28,
                "logistics" to 18,
                "bank" to 18,
                "app" to 16,
                "carrier" to 12,
                "travel" to 8
            )
        )
        return servicePools[category]?.random() ?: serviceSms.random()
    }

    private fun anchoredSmsEpoch(
        person: Person,
        phoneAnchorEpoch: MutableMap<String, Long>,
        startEpochMs: Long,
        endEpochMs: Long
    ): Long {
        val anchor = phoneAnchorEpoch[person.phone]
        if (anchor != null && Random.nextInt(100) < 58) {
            return nextEpochInRange(anchor, endEpochMs, 10L * 60_000L, 12L * 60 * 60_000L)
        }
        val epoch = when (person.group) {
            "家人" -> randomEpochWithHourBias(startEpochMs, endEpochMs, listOf(7, 8, 12, 13, 19, 20, 21))
            "同事", "客户" -> randomEpochWithHourBias(startEpochMs, endEpochMs, listOf(9, 10, 11, 14, 15, 16, 17))
            else -> randomEpoch(startEpochMs, endEpochMs, false)
        }
        phoneAnchorEpoch[person.phone] = epoch
        return epoch
    }

    private fun randomEpoch(startEpochMs: Long, endEpochMs: Long, preferDaytime: Boolean): Long {
        val zone = ZoneId.systemDefault()
        repeat(12) {
            val stamp = Random.nextLong(startEpochMs, endEpochMs + 1)
            val dateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(stamp), zone)
            val hour = dateTime.hour
            val weekday = dateTime.dayOfWeek != DayOfWeek.SATURDAY && dateTime.dayOfWeek != DayOfWeek.SUNDAY
            val allowed = if (preferDaytime) {
                (hour in 8..21 && Random.nextInt(100) < if (weekday) 85 else 65) || hour in 18..22
            } else {
                (hour in 7..23 && Random.nextInt(100) < if (weekday) 80 else 70) || hour in 21..23
            }
            if (allowed) return stamp
        }
        return Random.nextLong(startEpochMs, endEpochMs + 1)
    }

    private fun randomEpochWithHourBias(startEpochMs: Long, endEpochMs: Long, preferredHours: List<Int>): Long {
        val zone = ZoneId.systemDefault()
        if (preferredHours.isEmpty()) return randomEpoch(startEpochMs, endEpochMs, true)
        repeat(8) {
            val stamp = randomEpoch(startEpochMs, endEpochMs, true)
            val hour = LocalDateTime.ofInstant(Instant.ofEpochMilli(stamp), zone).hour
            if (hour in preferredHours || Random.nextInt(100) < 12) return stamp
        }
        return randomEpoch(startEpochMs, endEpochMs, true)
    }

    private fun nextEpochNearHours(baseEpochMs: Long, endEpochMs: Long, preferredHours: List<Int>): Long {
        val zone = ZoneId.systemDefault()
        val base = LocalDateTime.ofInstant(Instant.ofEpochMilli(baseEpochMs), zone)
        repeat(4) {
            val dayOffset = Random.nextLong(1, 4)
            val hour = if (preferredHours.isNotEmpty()) preferredHours.random() else base.hour
            val minute = listOf(0, 6, 12, 18, 25, 32, 40, 48, 55).random()
            val second = Random.nextInt(0, 50)
            val candidate = base.toLocalDate().plusDays(dayOffset).atTime(hour, minute, second).atZone(zone).toInstant().toEpochMilli()
            if (candidate <= endEpochMs) return candidate
        }
        return nextEpochInRange(baseEpochMs, endEpochMs, 12L * 60 * 60_000L, 3L * 24 * 60 * 60_000L)
    }

    private fun renderServiceMessage(sender: ServiceSender, template: String): String {
        var message = template
        if (sender.category == "verification") {
            message = message.replace(Regex("\\d{6}")) { randomDigits(6) }
        }
        message = message.replace(Regex("\\d+\\.\\d{2}")) {
            String.format(Locale.US, "%.2f", Random.nextDouble(18.0, 9800.0))
        }
        message = message.replace(Regex("\\d{4}")) { match ->
            if (Random.nextInt(100) < 45) randomDigits(match.value.length) else match.value
        }
        message = message.replace("12.6GB", String.format(Locale.US, "%.1fGB", Random.nextDouble(3.0, 28.0)))
        message = message.replace("7.4GB", String.format(Locale.US, "%.1fGB", Random.nextDouble(1.0, 16.0)))
        return "【模拟通知】$message"
    }

    private fun randomDigits(length: Int): String {
        return (1..length).joinToString("") { Random.nextInt(10).toString() }
    }

    private fun <T> weightedPick(options: List<Pair<T, Int>>): T {
        val total = options.sumOf { it.second }
        var roll = Random.nextInt(total)
        options.forEach { (value, weight) ->
            if (roll < weight) return value
            roll -= weight
        }
        return options.last().first
    }

    private fun nextEpochInRange(baseEpochMs: Long, endEpochMs: Long, minGapMs: Long, maxGapMs: Long): Long {
        val available = minOf(maxGapMs, endEpochMs - baseEpochMs)
        if (available <= 0) return baseEpochMs
        return baseEpochMs + Random.nextLong(minOf(minGapMs, available), available + 1)
    }
}
