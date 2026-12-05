// The sample catalog is stored in English. Translate it for display while keeping API values intact.
const catalog = {
  'Sri Lanka': '斯里兰卡',
  Galle: '加勒',
  Ella: '埃勒',
  Negombo: '尼甘布',
  Kandy: '康提',
  Weligama: '韦利格默',
  Sigiriya: '锡吉里耶',
  Bentota: '本托塔',
  Colombo: '科伦坡',
  'Nuwara Eliya': '努沃勒埃利耶',
  'Lighthouse Heritage Hotel Galle': '加勒灯塔遗产酒店',
  'Ella Terracotta Mountain Lodge': '埃勒赤陶山间旅舍',
  'Royal Golden Sands Negombo': '尼甘布皇家金沙酒店',
  'The Kandy Lakeview Manor': '康提湖景庄园',
  'The Weligama Bay Pavilion': '韦利格默海湾度假村',
  'Sigiriya Heritage Lodge': '锡吉里耶遗产旅舍',
  'Bentota Beachfront Villa': '本托塔海滨别墅',
  'Nuwara Eliya Tea Bungalow': '努沃勒埃利耶茶园别墅',
  '24 Lighthouse Street, Galle Fort': '加勒古堡灯塔街 24 号',
  '480 Canyon Vista Trail, Kital Ella': '基塔尔埃勒峡谷观景步道 480 号',
  '320 Lewis Place': '刘易斯广场 320 号',
  '12 Sangaraja Mawatha': '桑加拉贾大道 12 号',
  '45 Matara Road, Weligama': '韦利格默马特勒路 45 号',
  '85 Sigiriya Road': '锡吉里耶路 85 号',
  '110 Galle Road, Bentota': '本托塔加勒路 110 号',
  '44 Hakgala Road': '哈克加拉路 44 号',
  'Nestled inside the historic Galle Fort, this luxury boutique resort merges colonial architecture with modern 5-star comfort. Enjoy infinity pool access overlooking the Indian Ocean and dining at our lighthouse terrace restaurant.':
    '这家精品度假村坐落于历史悠久的加勒古堡内，将殖民时期的建筑与现代五星级设施融为一体。您可以在无边泳池俯瞰印度洋，也可在灯塔露台餐厅用餐。',
  'Surrounded by mist-covered tea plantations and panoramic views of Ella Rock, our lodge is a spiritual sanctuary. Enjoy private canyon viewpoints, fireplace suites, and guided mountain hikes.':
    '旅舍坐落于薄雾环绕的茶园之间，坐拥埃勒岩全景。您可以在私人观景点欣赏峡谷，入住带壁炉的套房，或跟随向导徒步登山。',
  'Overlooking the golden beaches of Negombo, this art-deco oceanfront resort offers a private beach, a luxury fitness center, and Michelin-star Sri Lankan seafood dining.':
    '这家装饰艺术风格的海滨度假村俯瞰尼甘布金色沙滩，设有私人海滩和高端健身中心，并供应米其林星级斯里兰卡海鲜料理。',
  'Perched on the hills overlooking the iconic Kandy Lake, this heritage manor offers infinity pool views, lush botanical gardens, and proximity to the Temple of the Sacred Tooth Relic.':
    '这座历史庄园坐落于山丘之上，俯瞰康提湖，拥有无边泳池和郁郁葱葱的花园，毗邻佛牙寺。',
  'A modern beachfront villa resort on Weligama Bay, designed for surfing enthusiasts and luxury travelers. Featuring private plunge pools, beachside lounges, and fresh organic dining.':
    '这座现代海滨别墅度假村位于韦利格默湾，适合冲浪爱好者和高端度假旅客。度假村提供私人小泳池、沙滩休息区及新鲜有机餐食。',
  'Overlooking the legendary Sigiriya Rock Fortress, this luxury eco-lodge is tucked away in private forest canopies. Features open-air decks, private plunge pools, and guided jungle tours.':
    '这家生态旅舍隐于林间，可眺望锡吉里耶狮子岩古堡。旅舍配有露天平台和私人小泳池，并提供有向导带领的丛林游览。',
  'Located on the pristine peninsula of Bentota, this high-end boutique villa offers direct private beach access, a river safari launch dock, and oceanfront suites.':
    '这座精品别墅坐落于本托塔半岛，设有海景套房和河上探险出发码头，可直接通往私人海滩。',
  "A restored 19th-century colonial tea planter's bungalow set amid rolling emerald tea gardens. Features wood fireplaces, private golf course access, and organic tea estate tours.":
    '这座修缮后的 19 世纪茶园别墅坐落于连绵的碧绿茶山间。住客可以使用柴火壁炉、前往私人高尔夫球场，还有机会参观有机茶园。',
  'Standard Room': '标准客房',
  'Deluxe Room': '豪华客房',
  'Family Suite': '家庭套房',
  'Executive Suite': '行政套房',
  'Presidential Penthouse': '总统顶层套房',
  'Classic comfort with modern touches, suitable for couples.': '经典舒适的客房配备现代设施，适合两人同行。',
  'Spacious layouts, ocean or mountain views, premium linens.': '房间布局宽敞，可欣赏海景或山景，并配备优质寝具。',
  'Separate living spaces and multiple beds, built for families.': '独立起居空间及多张床位，适合家庭入住。',
  'Luxury living areas, workspace, panoramic views, marble bathrooms.': '配备宽敞的起居区、办公区、全景视野和大理石浴室。',
  'The pinnacle of luxury. Private plunge pool, 24/7 butler service, private dining room.': '配有私人小泳池和独立餐厅，并提供全天候管家服务。',
  'High-Speed WiFi': '高速无线网络',
  'Infinity Pool Access': '无边泳池',
  'Climate Control A/C': '温控空调',
  'Smart LED TV': '智能液晶电视',
  'Gourmet Mini Bar': '精选迷你吧',
  'Valet Parking': '代客泊车',
  'Private Beach Access': '私人海滩',
  '24/7 Fitness Center': '全天开放的健身中心',
};

export function translateData(language, text) {
  return language === 'zh-CN' && typeof text === 'string' && Object.hasOwn(catalog, text)
    ? catalog[text]
    : text;
}
