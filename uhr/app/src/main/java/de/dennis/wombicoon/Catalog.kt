package de.dennis.wombicoon

// Standardwerte aus src/catalog.js
val DEFAULT_CATS = listOf(
    Cat("obst", "Obst & Gemüse", "🥦"),
    Cat("brot", "Brot & Backwaren", "🥖"),
    Cat("milch", "Milch & Käse", "🧀"),
    Cat("fleisch", "Fleisch & Fisch", "🥩"),
    Cat("tiefkuehl", "Tiefkühl", "🧊"),
    Cat("nudeln", "Nudeln, Reis & Vorrat", "🍝"),
    Cat("konserven", "Konserven & Soßen", "🥫"),
    Cat("fruehstueck", "Frühstück & Aufstrich", "🥣"),
    Cat("suess", "Süßes & Snacks", "🍫"),
    Cat("getraenke", "Getränke", "🥤"),
    Cat("gewuerze", "Gewürze & Backen", "🧂"),
    Cat("drogerie", "Drogerie", "🧴"),
    Cat("haushalt", "Haushalt", "🧽"),
    Cat("sonstiges", "Sonstiges", "🛒"),
)

private val ORDER = DEFAULT_CATS.map { it.id }

val DEFAULT_SHOPS = listOf(
    Shop("rewe", "REWE", ORDER), Shop("lidl", "Lidl", ORDER), Shop("penny", "Penny", ORDER),
    Shop("budni", "Budni", listOf("drogerie", "haushalt") + ORDER.filter { it != "drogerie" && it != "haushalt" }),
)

private val RAW = listOf(
    "obst" to "Äpfel,Bananen,Birnen,Trauben,Orangen,Zitronen,Limetten,Erdbeeren,Himbeeren,Blaubeeren,Kiwi,Mango,Ananas,Melone,Tomaten,Cherrytomaten,Gurke,Paprika,Zucchini,Aubergine,Karotten,Kartoffeln,Süßkartoffeln,Zwiebeln,Knoblauch,Lauchzwiebeln,Lauch,Brokkoli,Blumenkohl,Spinat,Salat,Eisbergsalat,Rucola,Champignons,Pilze,Mais,Ingwer,Avocado,Radieschen,Kohlrabi,Rotkohl,Weißkohl,Petersilie,Basilikum,Schnittlauch,Koriander",
    "brot" to "Brot,Brötchen,Toast,Toastbrot,Baguette,Laugenbrezel,Croissant,Vollkornbrot,Wraps,Tortillas,Pita,Burgerbrötchen,Aufbackbrötchen,Knäckebrot",
    "milch" to "Milch,Hafermilch,Mandelmilch,Sahne,Kochsahne,Sprühsahne,Schlagsahne,Sahnesteif,Butter,Margarine,Joghurt,Naturjoghurt,Skyr,Quark,Frischkäse,Schmand,Crème fraîche,Eier,Käse,Gouda,Mozzarella,Parmesan,Feta,Reibekäse,Scheibenkäse,Kefir,Buttermilch,Pudding",
    "fleisch" to "Hähnchenbrust,Hähnchenschenkel,Hackfleisch,Rinderhack,Schweinefilet,Steak,Bratwurst,Würstchen,Wiener,Schinken,Salami,Aufschnitt,Bacon,Lachs,Thunfisch,Garnelen,Fischstäbchen,Leberwurst,Putenbrust",
    "tiefkuehl" to "Pizza,Tiefkühlpizza,Pommes,Rösti,Eis,Speiseeis,Tiefkühlgemüse,Spinat TK,Beeren TK,Gemüsepfanne,Fischfilet TK,Nuggets,Lasagne,Kroketten",
    "nudeln" to "Spaghetti,Nudeln,Penne,Fusilli,Reis,Basmatireis,Couscous,Bulgur,Haferflocken,Mehl,Zucker,Linsen,Kichererbsen,Kartoffelpüree,Gnocchi,Instantnudeln,Semmelbrösel",
    "konserven" to "Tomaten gehackt,Tomatenmark,Passierte Tomaten,Tomatensoße,Pesto,Mais Dose,Kidneybohnen,Kichererbsen Dose,Thunfisch Dose,Kokosmilch,Ketchup,Senf,Mayonnaise,Sojasoße,Brühe,Gemüsebrühe,Essig,Olivenöl,Sonnenblumenöl,Rapsöl,Gurken,Oliven,Sauerkraut,Suppe",
    "fruehstueck" to "Müsli,Cornflakes,Cerealien,Marmelade,Nutella,Honig,Erdnussbutter,Haferbrei,Porridge,Streichwurst,Frühstücksspeck",
    "suess" to "Schokolade,Chips,Salzstangen,Gummibärchen,Kekse,Kuchen,Riegel,Müsliriegel,Nüsse,Erdnüsse,Popcorn,Bonbons,Lakritz,Waffeln,Pralinen",
    "getraenke" to "Wasser,Mineralwasser,Sprudel,Apfelsaft,Orangensaft,Saft,Cola,Limo,Fanta,Eistee,Bier,Wein,Sekt,Kaffee,Kaffeebohnen,Tee,Kakao,Energy Drink,Schorle,Spezi",
    "gewuerze" to "Salz,Pfeffer,Paprikapulver,Curry,Zimt,Oregano,Backpulver,Vanillezucker,Hefe,Speisestärke,Puderzucker,Kakaopulver,Gewürzmischung,Muskat,Chili",
    "drogerie" to "Zahnpasta,Zahnbürste,Shampoo,Duschgel,Seife,Deo,Handcreme,Körperlotion,Rasierer,Watte,Wattepads,Taschentücher,Tampons,Binden,Sonnencreme,Haargel,Spülung,Gesichtscreme,Mundwasser,Zahnseide,Pflaster",
    "haushalt" to "Toilettenpapier,Küchenrolle,Spülmittel,Spülmaschinentabs,Waschmittel,Weichspüler,Müllbeutel,Gefrierbeutel,Alufolie,Backpapier,Schwämme,Putzmittel,Allzweckreiniger,Glühbirne,Batterien,Kerzen,Streichhölzer,Klarspüler,WC-Reiniger,Frischhaltefolie,Spülmaschinensalz",
)

// Artikelname (klein) zu Schreibweise und Kategorie
val BUILTIN: Map<String, Pair<String, String>> = RAW.flatMap { (cat, l) -> l.split(",").map { norm(it) to (it to cat) } }.toMap()

val DEFAULT_RULES = listOf(
    "dudi" to "logi",
    "lidl" to "supermarkt",
    "rewe" to "supermarkt",
    "penny" to "supermarkt",
    "edeka" to "supermarkt",
    "aldi" to "supermarkt",
    "einkauf" to "supermarkt",
    "budni" to "drogerie",
    "rossmann" to "drogerie",
    "apotheke" to "drogerie",
    "h&m" to "kleidung",
    "zalando" to "kleidung",
    "adidas" to "kleidung",
    "deutsche bahn" to "reisen",
    "db " to "reisen",
    "flixtrain" to "reisen",
    "flixbus" to "reisen",
    "hotel" to "urlaub",
    "premier inn" to "urlaub",
    "döner" to "essen",
    "hardal" to "essen",
    "restaurant" to "essen",
    "mcdonald" to "essen",
    "bauhaus" to "wohnung",
    "ikea" to "wohnung",
    "steam" to "gaming",
    "playstation" to "gaming",
    "kino" to "event",
)
