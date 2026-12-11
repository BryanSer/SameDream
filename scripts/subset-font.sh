#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# Dynamic HarfBuzz (hb-subset) Font Subsetter & Glyph Verifier for Same Dream
# - Scans all Kotlin sources in composeApp / shared-* / server + Chinese docs
# - Adds ~1,500-2,200 high-frequency everyday Chinese chars for player input
# - Produces a slim static-weight (wght=500) TTF (~65%+ smaller than full VF)
# - Verifies 0 missing glyphs across all UI string literals
# ==============================================================================

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT_FONT="$ROOT_DIR/composeApp/src/commonMain/composeResources/font/samedream_zh.ttf"
MASTER_FONT="${1:-${MASTER_FONT_PATH:-/tmp/NotoSansSC-VF.ttf}}"

if ! command -v hb-subset >/dev/null 2>&1; then
  echo "Error: hb-subset not found. Install HarfBuzz (e.g. brew install harfbuzz)." >&2
  exit 1
fi

if [[ ! -f "$MASTER_FONT" ]]; then
  echo "Downloading open-source NotoSansSC variable TTF (SIL OFL) to $MASTER_FONT ..."
  curl -fsSL "https://github.com/google/fonts/raw/main/ofl/notosanssc/NotoSansSC%5Bwght%5D.ttf" -o "$MASTER_FONT" \
    || curl -fsSL "https://raw.githubusercontent.com/notofonts/noto-cjk/main/Sans/Variable/TTF/Subset/NotoSansSC-VF.ttf" -o "$MASTER_FONT"
fi

TMP_CHARS="$(mktemp /tmp/samedream_chars.XXXXXX.txt)"
TMP_OUT_FONT="$(mktemp /tmp/samedream_zh.XXXXXX.ttf)"
trap 'rm -f "$TMP_CHARS" "$TMP_OUT_FONT"' EXIT
export LC_ALL="${LC_ALL:-en_US.UTF-8}"
export LANG="${LANG:-en_US.UTF-8}"

python3 - "$ROOT_DIR" "$TMP_CHARS" <<'PY'
import os, sys

root_dir, out_txt = sys.argv[1], sys.argv[2]
chars = set(chr(c) for c in range(0x20, 0x7F))
chars.update("，。！？、；：‘’“”（）【】《》—…·「」『』★☆✓✔✕✖●•+-×÷=<>≤≥≠￥¥℃％‰")

# 1. Scan ALL Kotlin source files (guarantees 100% coverage of UI & engine copy)
for sub in ("composeApp/src", "shared-core/src", "shared-protocol/src", "server/src"):
    base = os.path.join(root_dir, sub)
    if not os.path.isdir(base):
        continue
    for dp, _, files in os.walk(base):
        for fn in files:
            if fn.endswith(".kt"):
                chars.update(open(os.path.join(dp, fn), encoding="utf-8", errors="ignore").read())

# 2. Scan project Chinese Markdown docs (rich everyday modern Chinese vocabulary across A-Z)
for md in ("README.md", "RESEARCH.md", "ARCHITECTURE.md", "ART_AND_TERMINOLOGY.md", "CONDITION_AND_INTERACTION_SPEC.md"):
    p = os.path.join(root_dir, md)
    if os.path.isfile(p):
        chars.update(open(p, encoding="utf-8", errors="ignore").read())

# 3. Curated high-frequency A-Z Chinese supplement for player nicknames, scratchpad notes & custom level titles
everyday_hanzi = (
    "的一是不了人我在有他这为之大来以个中上们到说国和地也子时道出而要于就下得可你年生自会那后能对着事其里所去行过家十用发天如然作方成者多日都三小军二无同么经法当起与好看学进种将还分此心前面又定见只主没公从"
    "知民样现分将外但身些与高意进把法此实回二理美点月明其种声全工己话儿者向情部正名定女问力机给等几很业最间新什打便位因重被走电四第门相次东政海口使教西再平真听世气信北少关并内加化由却代军产入先山五太"
    "水万市眼体别处总才场师书比住员九笑性通目报立马命张活难神数件安表原车白应路期叫死常提感金何更反合放做系计或司利受光王果亲界及今京务制解各任至清物台象记边共风战干接它许八特觉望直服毛林题建南度统色"
    "字请交爱让认算论百吃义科怎样些把从给向为被让叫使把被连给跟和与同或但而却虽因所如若则就才都也又再还总常曾刚正已将要能会可应须敢愿想爱怕喜怒哀乐悲欢离合甜酸苦辣咸香臭冷热暖凉干湿明暗亮黑灰白红橙黄绿"
    "青蓝紫粉棕褐金银铜铁锡玉石木火土水风雷雨雪霜雾云霞虹星月阳日夜晨午晚春秋冬东西南北中上下左右前后内外里表高低长短大小多少轻重快慢早晚远近新旧好坏美丑真假善恶对错是非难易忙闲穷富贵贱强弱胖瘦老少男女"
    "父母爸妈爷奶叔伯姨姑哥姐弟妹夫妻儿女孙友朋伴邻客主师徒医生护警兵农工商学士官长王后皇帝仙神佛鬼妖魔龙凤虎豹狮熊狼狐狸猫狗犬兔鼠牛羊马猪鸡鸭鹅鸟鸽鹰燕蝶蜂蚁鱼虾蟹龟蛇蛙鲸豚企鹅海豚熊猫柯基柴犬橘猫"
    "布偶英短美短暹罗奶牛三花白猫黑猫灰猫小猫大猫喵汪叽咕嘎呼噜哈哈嘿嘿嘻嘻呵呵呜呜哇哇呀哦嗯啊呢吧嘛啦呗哟噢喂哎嗨哈喽你好谢谢对不起没关系加油冲鸭厉害牛逼绝绝子太棒啦真不错超赞满分好评给力稳了赢啦输啦"
    "开心快乐幸福温暖治愈可爱萌酷帅飒优雅复古极简现代古典奇趣波普奶油粉彩像素小屋客厅卧室浴室厨房阳台书房玄关花园庭院阁楼地下室屋顶楼梯走廊窗户大门木门地板地毯瓷砖壁纸墙漆沙发茶几电视书架衣柜床头柜餐桌"
    "餐椅冰箱灶台橱柜浴缸洗手台镜子马桶花盆绿植盆栽吊灯台灯落地灯壁灯壁画挂画相框海报时钟摆件花瓶雕塑招财猫唱片机黑胶咖啡机茶壶杯子抱枕靠垫毛毯窗帘书本笔记本铅笔钢笔橡皮尺子剪刀胶带纸条信封明信片礼物"
    "礼盒缎带气球蛋糕饼干面包奶茶咖啡果汁茶水汽水可乐雪碧冰淇淋布丁果冻巧克力糖果草莓蓝莓樱桃桃子苹果梨子香蕉橘子橙子柠檬西瓜葡萄芒果菠萝椰子抹茶芝士芝士蛋糕提拉米苏马卡龙可颂吐司三明治汉堡披萨拉面寿司"
    "火锅烤肉烧烤炸鸡薯条米饭面条饺子包子馒头汤圆粽子月饼春卷蛋挞薯片坚果开心果腰果核桃杏仁花生瓜子"
    "赵钱孙李周吴郑王冯陈褚卫蒋沈韩杨朱秦尤许何吕施张孔曹严华金魏陶姜戚谢邹喻柏水窦章云苏潘葛奚范彭郎鲁韦昌马苗凤花方俞任袁柳酆鲍史唐费廉岑薛雷贺倪汤滕殷罗毕郝邬安常乐于时傅皮卞齐康伍余元卜顾孟平黄"
    "和穆萧尹姚邵湛汪祁毛禹狄米贝明臧计伏成戴谈宋茅庞熊纪舒屈项祝董梁杜阮蓝闵席季麻强贾路娄危江童颜郭梅盛林刁钟徐邱骆高夏蔡田樊胡凌霍虞万支柯昝管卢莫经房裘缪干解应宗丁宣贲邓郁单杭洪包诸左石崔吉钮龚"
    "程嵇邢滑裴陆荣翁荀羊於惠甄曲家封芮羿储靳汲邴糜松井段富巫乌焦巴弓牧隗山谷车侯宓蓬全郗班仰秋仲伊宫宁仇栾暴甘钭厉戎祖武符刘景詹束龙叶幸司韶郜黎蓟薄印宿白怀蒲邰从鄂索咸籍赖卓蔺屠蒙池乔阴鬱胥能苍双"
    "闻莘党翟谭贡劳逄姬申扶堵冉宰郦雍郤璩桑桂濮牛寿通边扈燕冀郏浦尚农温别庄晏柴瞿阎充慕连茹习宦艾鱼容向古易慎戈廖庾终暨居衡步都耿满弘匡国文寇广禄阙东欧殳沃利蔚越夔隆师巩厍聂晁勾敖融冷訾辛阚那简饶空"
    "曾毋沙乜养鞠须丰巢关蒯相查后荆红游竺权逯盖益桓公"
)
chars.update(everyday_hanzi)

# Keep only printable chars + valid CJK/symbols (drop control chars)
clean = sorted(ch for ch in chars if ord(ch) >= 0x20 and ch != "\x7f")
with open(out_txt, "w", encoding="utf-8") as f:
    f.write("".join(clean))
print(f"Collected {len(clean)} unique characters for hb-subset.")
PY

mkdir -p "$(dirname "$OUT_FONT")"
hb-subset "$MASTER_FONT" \
  --text-file="$TMP_CHARS" \
  --output-file="$TMP_OUT_FONT" \
  --variations="wght=500" \
  --no-hinting
mv "$TMP_OUT_FONT" "$OUT_FONT"

FONT_BYTES="$(wc -c < "$OUT_FONT" | tr -d ' ')"
echo "Generated $OUT_FONT ($((FONT_BYTES / 1024)) KB)"

# Verify 0 missing glyphs across all Kotlin UI & engine string literals
python3 - "$ROOT_DIR" "$OUT_FONT" <<'PY'
import os, re, struct, sys

root_dir, font_path = sys.argv[1], sys.argv[2]
data = open(font_path, "rb").read()
num_tables = struct.unpack(">H", data[4:6])[0]
cmap_off = next(
    struct.unpack(">I", data[12 + i * 16 + 8 : 12 + i * 16 + 12])[0]
    for i in range(num_tables)
    if data[12 + i * 16 : 12 + i * 16 + 4] == b"cmap"
)
num_sub = struct.unpack(">H", data[cmap_off + 2 : cmap_off + 4])[0]
cps = set()
for i in range(num_sub):
    so = cmap_off + struct.unpack(">HHI", data[cmap_off + 4 + i * 8 : cmap_off + 12 + i * 8])[2]
    fmt = struct.unpack(">H", data[so : so + 2])[0]
    if fmt == 4:
        sc = struct.unpack(">H", data[so + 6 : so + 8])[0] // 2
        ends = struct.unpack(f">{sc}H", data[so + 14 : so + 14 + 2 * sc])
        starts = struct.unpack(f">{sc}H", data[so + 16 + 2 * sc : so + 16 + 4 * sc])
        for s, e in zip(starts, ends):
            if s != 0xFFFF:
                for c in range(s, e + 1):
                    cps.add(c)
    elif fmt == 12:
        ng = struct.unpack(">I", data[so + 12 : so + 16])[0]
        for g in range(ng):
            s, e, _ = struct.unpack(">III", data[so + 16 + g * 12 : so + 28 + g * 12])
            for c in range(s, e + 1):
                cps.add(c)

missing = {}
for rd in ("composeApp/src", "shared-core/src/commonMain"):
    base = os.path.join(root_dir, rd)
    for dp, _, files in os.walk(base):
        for fn in files:
            if not fn.endswith(".kt"):
                continue
            p = os.path.join(dp, fn)
            txt = re.sub(r"//.*", "", re.sub(r"/\*.*?\*/", "", open(p, encoding="utf-8").read(), flags=re.S))
            for m in re.finditer(r'"([^"\\]*(?:\\.[^"\\]*)*)"', txt):
                for ch in m.group(1):
                    if ord(ch) > 127 and ord(ch) not in cps:
                        missing.setdefault(ch, []).append(os.path.relpath(p, root_dir))

print(f"FONT_GLYPHS: {len(cps)} | MISSING: {len(missing)}")
if missing:
    for ch, fs in sorted(missing.items()):
        print(f"  MISSING U+{ord(ch):04X} {ch!r} -> {sorted(set(fs))}", file=sys.stderr)
    sys.exit(1)
PY
