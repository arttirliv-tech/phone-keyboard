package com.phonekeyboard.app;

/** Windows shortcuts from Microsoft Support; physical HID usages, independent of UI language. */
public final class ShortcutCatalog {
    public static final String[] GROUPS={"Окна и Windows","Текст и правка","Браузер и вкладки","Язык и раскладка"};
    public static final class Entry {
        public final int group,modifiers;public final String chord,title;public final int[] keys;
        Entry(int group,String chord,String title,int modifiers,int... keys) {
            this.group=group;this.chord=chord;this.title=title;this.modifiers=modifiers;this.keys=keys;
        }
    }
    public static final Entry[] ALL={
        new Entry(0,"Win + R","Выполнить",8,21),
        new Entry(0,"Alt + Tab","Следующее окно",4,43),
        new Entry(0,"Alt + Shift + Tab","Предыдущее окно",6,43),
        new Entry(0,"Win + Tab","Представление задач",8,43),
        new Entry(0,"Ctrl + Alt + Tab","Выбор окна стрелками",5,43),
        new Entry(0,"Win + E","Проводник",8,8),
        new Entry(0,"Win + D","Рабочий стол",8,7),
        new Entry(0,"Win + I","Параметры Windows",8,12),
        new Entry(0,"Win + S","Поиск",8,22),
        new Entry(0,"Ctrl + Shift + Esc","Диспетчер задач",3,41),
        new Entry(0,"Win + Shift + S","Снимок области экрана",10,22),
        new Entry(0,"Alt + F4","Закрыть окно",4,61),
        new Entry(0,"Win + L","Заблокировать Windows",8,15),
        new Entry(0,"Win + ←","Окно слева",8,80),
        new Entry(0,"Win + →","Окно справа",8,79),
        new Entry(1,"Ctrl + A","Выделить всё",1,4),
        new Entry(1,"Ctrl + C","Копировать",1,6),
        new Entry(1,"Ctrl + V","Вставить",1,25),
        new Entry(1,"Ctrl + X","Вырезать",1,27),
        new Entry(1,"Ctrl + Z","Отменить",1,29),
        new Entry(1,"Ctrl + Y","Повторить",1,28),
        new Entry(1,"Ctrl + S","Сохранить",1,22),
        new Entry(1,"Ctrl + F","Найти",1,9),
        new Entry(1,"Ctrl + P","Печать",1,19),
        new Entry(1,"Win + V","История буфера обмена",8,25),
        new Entry(2,"Ctrl + L","Адресная строка",1,15),
        new Entry(2,"Ctrl + T","Новая вкладка",1,23),
        new Entry(2,"Ctrl + W","Закрыть вкладку",1,26),
        new Entry(2,"Ctrl + Shift + T","Вернуть закрытую вкладку",3,23),
        new Entry(2,"Ctrl + Tab","Следующая вкладка",1,43),
        new Entry(2,"Ctrl + Shift + Tab","Предыдущая вкладка",3,43),
        new Entry(2,"Ctrl + R","Обновить страницу",1,21),
        new Entry(2,"Ctrl + N","Новое окно",1,17),
        new Entry(2,"F11","Полный экран",0,68),
        new Entry(3,"Ctrl + Shift","Смена раскладки, если назначено",3),
        new Entry(3,"Alt + Shift","Смена языка, если назначено",6),
        new Entry(3,"Win + Space","Следующий язык ввода",8,44),
        new Entry(3,"Win + Shift + Space","Предыдущий язык ввода",10,44)
    };
    private ShortcutCatalog() {}
}
