package com.homebot.core;

/**
 * "Память" бота об элементах Homescapes: как каждый элемент ломается и что из этого следует для ходов.
 * Источники: официальная справка Playrix (Match-3 elements) и вики игры.
 *
 * Бот ВИДИТ по картинке пока только: обычные фишки, бустеры (фиолетовые и разноцветные),
 * коробки (CRATE) и орехи (NUT). Всё остальное, что занимает клетку и не двигается, он видит как
 * неопознанное препятствие (BLOCK) и обращается с ним как с самым частым типом: ломается совпадениями рядом.
 * Новые типы добавляются двумя шагами: цвет в Vision.obstacleType и категория здесь.
 */
public final class Knowledge {
    private Knowledge() {}

    /** Как элемент убирается. */
    public enum ClearBy {
        /** Совпадения или взрывы рядом (коробки, ящики, лёд, цепи, ваза, мыло, плющ, пар, пена...). */
        MATCH_NEXT,
        /** Только взрыв бустера рядом (орехи, паутина, статуи, каменная резьба, картотека, кирпичная стена...). */
        POWERUP_ONLY,
        /** Совпадения рядом того же цвета (цветные коробки, лавовая лампа, лимонад, будильник, банки с вареньем). */
        COLOR_MATCH,
        /** Падает вниз и собирается внизу поля (пончики). */
        COLLECT_BOTTOM,
        /** Неразрушимо, не мешает совпадениям (стены, попугай, мыльница-генератор). */
        UNBREAKABLE
    }

    // Названия по официальной справке и вики (англ. / рус.), сгруппированы по способу уничтожения.
    public static final String[] MATCH_NEXT = {
            "Boxes/Коробки", "Chains/Цепи", "Ice/Лёд", "Vase/Ваза", "Surprise Box/Коробка-сюрприз",
            "Cherries under Jelly/Вишни под желе", "Apples on platters/Яблоки на блюдах", "Cookies/Печенье",
            "Ring Boxes/Коробки с кольцами", "Cat Houses/Домики котят", "Puzzles/Пазлы", "Steam/Пар",
            "Foam/Пена", "Suds, Rich Suds/Мыльная пена", "Oil, Oil Pitcher/Масло", "Ivy/Плющ",
            "Window Blinds/Жалюзи", "Tape Measure/Рулетка", "Bear-in-a-Box/Мишка в коробке", "Watches/Часы",
            "Capsule/Капсула", "Sugar Border/Сахарная кайма", "Ribbons with Bows/Ленты с бантами",
            "Carpet, Carpet Rolls/Ковёр", "Gramophone/Граммофон", "Toaster/Тостер", "Cookie Stack/Стопка печенья",
            "Containers of Corn/Контейнеры с кукурузой", "Ball of Yarn/Клубок", "Phone/Телефон (только пока звонит)",
            "Flower Pots/Цветочные горшки", "Water Buckets/Вёдра", "Cat Treats/Лакомства", "Jelly Package/Желе",
            "Blanket/Одеяло", "Feather/Перо", "Ducky/Уточка", "Plasma Ball/Плазменный шар", "Piñata/Пиньята"};

    public static final String[] POWERUP_ONLY = {
            "Hazelnuts, Walnut/Орехи", "Cobwebs/Паутина (ещё и не даёт менять фишки местами)", "Statues/Статуи",
            "Rock Carvings/Каменная резьба", "Filing Cabinets/Картотека", "Brick wall/Кирпичная стена",
            "Suitcase and Hats/Чемодан", "Arcade Machine/Аркада (крышка)", "Refrigerators/Холодильники",
            "Ceramic Tiles/Плитка (покрытие)"};

    public static final String[] COLOR_MATCH = {
            "Colored boxes/Цветные коробки", "Lava Lamp/Лавовая лампа", "Lemonade/Лимонад",
            "Alarm Clock/Будильник (таймер!)", "Jam Jars/Банки с вареньем", "Color Lock/Цветной замок"};

    public static final String[] COLLECT_BOTTOM = {"Donuts/Пончики", "Cupcake/Кекс на ленте"};

    public static final String[] UNBREAKABLE = {
            "Wall/Стена (нельзя менять фишки через неё)", "Parrot/Попугай", "Soap Foamer/Мыльница"};

    /** Распространяются по полю: чем раньше убрать, тем лучше (мыло, масло, плющ, ледяная бомба, ржавчина). */
    public static final String[] SPREADING = {
            "Suds/Мыльная пена", "Rich Suds/Густая пена", "Oil/Масло", "Ivy/Плющ", "Ice Bomb/Ледяная бомба (таймер!)",
            "Soap/Мыло", "Bottle with paint/Бутылка с краской", "Tube of Paint/Тюбик с краской"};

    /** Производят фишки и предметы: освобождайте место под ними (генераторы). */
    public static final String[] GENERATORS = {
            "Generator/Генератор", "Donut Maker/Пончиковая машина", "Soap Foamer/Мыльница", "Toaster/Тостер",
            "Gramophone/Граммофон", "Cooking Pots/Кастрюли"};

    /** Собираются (цели уровня) рядом с препятствием или на его месте. */
    public static final String[] COLLECT_GOALS = {
            "Bookshelves/Книжные полки (синие книги)", "Light Bulbs/Лампочки", "Keys/Ключи", "Cheese/Сыр",
            "Camera/Фотоаппарат", "Goblet/Кубок", "Chest with Keys/Сундук с ключами", "Stained Glass/Витраж",
            "Lanterns/Фонарики", "Cake/Торт (свечи)", "Brooches/Броши", "Origami/Оригами", "Pool Table/Бильярд",
            "Color Pencils/Карандаши", "Compasses/Компасы", "Magic Hats/Волшебные шляпы", "Chess Piece/Шахматы",
            "Jester/Шуты", "Cat Treat/Лакомство кота", "Cat Houses/Домики котят"};

    /** Механики поля: влияют на падение и обмен фишек. */
    public static final String[] MECHANICS = {
            "Portals/Порталы (фишки перелетают)", "Gravitation/Гравитация (фишки падают в другую сторону)",
            "Vacuum/Пылесос", "Plasma Globe/Плазменный шар", "Parrot/Попугай", "Carpet/Ковёр",
            "Timer/Таймер", "Explosive Barrel/Взрывная бочка", "Balloon/Шар на верёвках",
            "Window Blinds/Жалюзи"};

    /** Сколько названий элементов в базе (для проверки). */
    public static int count() {
        return MATCH_NEXT.length + POWERUP_ONLY.length + COLOR_MATCH.length + COLLECT_BOTTOM.length
                + UNBREAKABLE.length + SPREADING.length + GENERATORS.length + COLLECT_GOALS.length + MECHANICS.length;
    }

    /** Категория по названию (ищет по подстроке без учёта регистра); null, если такого нет в базе. */
    public static String categoryOf(String name) {
        String n = name.toLowerCase(java.util.Locale.ROOT);
        Object[][] groups = {
                {"ломается совпадениями рядом", MATCH_NEXT}, {"только бустером", POWERUP_ONLY},
                {"совпадения нужного цвета", COLOR_MATCH}, {"падает вниз поля", COLLECT_BOTTOM},
                {"неразрушимо", UNBREAKABLE}, {"расползается - убирать скорее", SPREADING},
                {"генератор", GENERATORS}, {"цель-коллекция", COLLECT_GOALS}, {"механика поля", MECHANICS}};
        for (Object[] g : groups) {
            for (String e : (String[]) g[1]) {
                if (e.toLowerCase(java.util.Locale.ROOT).contains(n)) return (String) g[0];
            }
        }
        return null;
    }

    // Веса оценки хода (см. MoveFinder).
    /** За каждую коробку/неопознанное препятствие, соседнюю с убранными клетками. */
    public static final double W_ADJ_OBSTACLE = 10.0;
    /** За орех рядом с местом, где сработает бустер (орехи ломаются только им). */
    public static final double W_NUT_POWERUP = 28.0;
    /** Множитель за создание бустеров (4 и 5 в ряд, угол), если на поле есть орехи. */
    public static final double POWERUP_BUILD_MULT_WITH_NUTS = 2.2;
}
