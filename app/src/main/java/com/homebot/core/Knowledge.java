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

    // Веса оценки хода (см. MoveFinder).
    /** За каждую коробку/неопознанное препятствие, соседнюю с убранными клетками. */
    public static final double W_ADJ_OBSTACLE = 10.0;
    /** За орех рядом с местом, где сработает бустер (орехи ломаются только им). */
    public static final double W_NUT_POWERUP = 28.0;
    /** Множитель за создание бустеров (4 и 5 в ряд, угол), если на поле есть орехи. */
    public static final double POWERUP_BUILD_MULT_WITH_NUTS = 2.2;
}
