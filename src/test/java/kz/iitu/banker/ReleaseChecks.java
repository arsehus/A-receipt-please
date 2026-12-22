package kz.iitu.banker;

import javafx.application.Platform;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.scene.input.*;
import javafx.scene.layout.StackPane;
import kz.iitu.banker.db.*;
import kz.iitu.banker.logic.*;
import kz.iitu.banker.model.*;
import kz.iitu.banker.ui.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

/** Запуск без управления мышью пользователя. База в памяти, снимки в target. */
public final class ReleaseChecks {
    private static final Path OUT = Path.of("target", "release-checks");
    private static DesktopView desktop;
    private static GameEngine game;
    private static Scene scene;

    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        System.out.println("PASS " + name);
    }

    private static void logic() throws Exception {
        try (var db = new Database(":memory:")) {
            var rules = new RuleBook();
            var generator = new ClientGenerator(new ParamDao(db), rules, new Random(71));
            var apps = new ApplicationDao(db);
            check(Portfolio.read(db, 1, false).total()==0, "empty portfolio");
            for (int d=1; d<=30; d++) {
                if (rules.unlockedOn(d).size()!=1 || rules.active(d).size()!=d) throw new AssertionError(d);
            }
            check(Difficulty.vipChance(20)==0 && Difficulty.vipChance(21)<.02, "30 orders, late VIP");
            Client good = generator.generate(2,List.of(),false);
            Client bad = generator.generate(2,List.of(),true);
            var report = StatementReport.of(good);
            check(report.chance()>StatementReport.of(bad).chance() && report.equals(StatementReport.of(good)), "day 2 contrast");
            check(report.totalIncome()==good.getStatement().stream().filter(t -> t.amount()>0).mapToLong(Transaction::amount).sum()
                    && report.months().get(5).balance()==good.getBalance(), "chart matches statement");
            check(StatementReport.of(new Client()).chance()==0 && ProductType.CREDIT.payment(1,0)==0, "empty inputs");
            for (var field : Inspection.Field.values()) {
                var c = generator.generate(3,List.of(),false);
                var fields = new StatementFields(c,3);
                for (var f : Inspection.Field.values()) if (!fields.registry(f).equals(fields.printed(f))) throw new AssertionError(f);
                c.inspection().forge(field);
                check(!c.inspection().detected() && !fields.printed(field).equals(fields.registry(field))
                    && !rules.violations(c,new RuleContext(3,Fmt.dateOfDay(3),List.of())).isEmpty(), "forged " + field);
                c.inspection().inspect(field);
                if (!c.inspection().detected()) throw new AssertionError(field);
            }
            var forged = generator.generate(3,List.of(),false);
            forged.inspection().forge(Inspection.Field.DATE);
            forged.inspection().inspect(Inspection.Field.DATE);
            new ClientDao(db).insert(forged);
            apps.archive(forged,new ApplicationDao.ArchiveInfo(3,1,0,600,"EXPIRED",null,null,false,0,null));
            try (var st=db.connection().createStatement(); var row=st.executeQuery("SELECT * FROM application")) {
                check(row.next() && "DATE".equals(row.getString("forged_field")) && row.getBoolean("detected")
                        && row.getInt("estimate")==StatementReport.of(forged).chance(),"inspection archive");
            }
            double sum = 0;
            for (int i=0; i<4; i++) {
                Client c = generator.generate(2,List.of(),i==1 || i==2);
                boolean yes = i%2==0;
                if (yes) sum+=c.getTruth().riskScore();
                new ClientDao(db).insert(c);
                apps.archive(c,new ApplicationDao.ArchiveInfo(2,i,0,1,"DECIDED",yes,i<2,false,100,null));
            }
            Portfolio p = Portfolio.read(db,2,false);
            check(p.days().get(0).risk()==sum/2 && p.counts().equals(List.of(1,1,1,1)) && p.percent(0)==25, "SQL risk and four outcomes");
            var thirds = new Portfolio(List.of(), List.of(1,1,1,0));
            check(Math.abs(thirds.percent(0)+thirds.percent(1)+thirds.percent(2)-100)<.00001,"percent rounding");
            check(Portfolio.read(db,8,true).total()==4 && Portfolio.read(db,9,true).total()==0, "rolling week");
        }
    }

    private static void fx(Runnable job) throws Exception {
        var f = new FutureTask<Void>(job, null);
        Platform.runLater(f);
        f.get(30,TimeUnit.SECONDS);
    }

    private static <T> T field(Object object, String name) {
        try {
            var f = object.getClass().getDeclaredField(name);
            f.setAccessible(true);
            @SuppressWarnings("unchecked") T value = (T) f.get(object);
            return value;
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    private static void invoke(String name) {
        try {
            var m = GameEngine.class.getDeclaredMethod(name);
            m.setAccessible(true);
            m.invoke(game);
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    private static void shot(String name) throws Exception {
        Thread.sleep(390);
        fx(() -> {
            var img = scene.snapshot(null);
            int w=(int)img.getWidth(), h=(int)img.getHeight();
            int[] rgb=new int[w*h];
            img.getPixelReader().getPixels(0,0,w,h,PixelFormat.getIntArgbInstance(),rgb,0,w);
            var out = new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
            out.setRGB(0,0,w,h,rgb,0,w);
            try { ImageIO.write(out,"png",OUT.resolve(name+".png").toFile()); }
            catch (Exception e) { throw new RuntimeException(e); }
        });
    }

    private static void click(String text) {
        for (Node n : scene.getRoot().lookupAll(".button"))
            if (n instanceof Button b && text.equals(b.getText()) && !b.isDisabled()) { b.fire(); return; }
        throw new AssertionError("Missing " + text);
    }

    private static MouseEvent mouse(javafx.event.EventType<MouseEvent> type, double x, double y) {
        return new MouseEvent(type,x,y,x,y,MouseButton.PRIMARY,1,false,false,false,false,true,
                false,false,false,false,false,null);
    }

    private static void key(KeyCode code) {
        javafx.event.Event.fireEvent(scene, new KeyEvent(KeyEvent.KEY_PRESSED,"","",code,false,false,false,false));
    }

    private static void nextDay() throws Exception {
        fx(() -> invoke("endDay"));
        Thread.sleep(310);
        fx(() -> click("К СЛЕДУЮЩЕМУ ДНЮ"));
        Thread.sleep(620);
    }

    private static void ui(Database db) throws Exception {
        fx(() -> {
            Fonts.load();
            var settings=new SettingsDao(db);
            settings.put("animations","false");
            settings.put("music","false");
            settings.put("effects","0");
            settings.put(Tutorial.KEY_DONE,"true");
            game=new GameEngine(db);
            desktop=new DesktopView(game,settings,new KeyBindings(settings));
            StackPane root=new StackPane(desktop);
            scene=new Scene(root,1280,720);
            scene.getStylesheets().add(Main.class.getResource("/css/style.css").toExternalForm());
            new Splash().play(root, scene, () -> {desktop.attach(scene); desktop.showIntro();});
        });
        Thread.sleep(1200);
        shot("00-splash");
        fx(() -> key(KeyCode.A));
        Thread.sleep(1200);
        shot("00-start");
        fx(() -> {
            check(!game.isRunning() && game.saves().isEmpty(), "empty start menu");
            click("НОВАЯ ИГРА");
        });
        Thread.sleep(300);
        shot("01-welcome");
        fx(() -> click("К ОБУЧЕНИЮ"));
        Thread.sleep(400);
        shot("02-desktop");
        fx(() -> {
            PixelWindow requests = field(desktop,"requests");
            var title = requests.getTop();
            var origin = desktop.localToScene(0,0);
            var pos = title.localToScene(15, 8);
            title.getOnMousePressed().handle(mouse(MouseEvent.MOUSE_PRESSED,pos.getX(),pos.getY()));
            title.getOnMouseDragged().handle(mouse(MouseEvent.MOUSE_DRAGGED,2500,2100));
            check(requests.getLayoutX()+requests.getWidth()<=1280 && requests.getLayoutY()+requests.getHeight()<=680
                    && origin.equals(desktop.localToScene(0,0)), "drag right / bottom");
            title.getOnMouseDragged().handle(mouse(MouseEvent.MOUSE_DRAGGED,-1000,-600));
            check(requests.getLayoutX()==0 && requests.getLayoutY()==0,"drag left / top");
            requests.relocate(100,10);
            check(game.messages().size()==1 && game.messages().get(0).sender()==Sender.NEWS,"one morning order");
            check(game.activeProperty().get()!=null && game.applicationNumberProperty().get()==1,"key did not approve");
            var start=desktop.lookup(".start-button");
            var tab=desktop.lookup(".task-button");
            check(start.localToScene(start.getLayoutBounds()).getMinY()==tab.localToScene(tab.getLayoutBounds()).getMinY(),"task alignment");
            game.decide(true);
            game.decide(true);
            game.setPaused(true);
        });
        Thread.sleep(610);
        fx(() -> {
            check(game.activeProperty().get()==null && !game.isClockRunning(),"pause freezes gap");
            game.setPaused(false);
        });
        Thread.sleep(650);
        fx(() -> {
            check(game.applicationNumberProperty().get()==2,"double submit");
            game.decide(false);
            game.reputationProperty().set(0);
            check(game.isRunning(),"zero does not end shift");
            game.reputationProperty().set(50);
        });
        nextDay();
        fx(() -> key(KeyCode.S));
        shot("03-statement");
        fx(() -> check(desktop.lookupAll(".label").stream().anyMatch(n -> n instanceof Label l && l.getText().startsWith("№2 ")), "day 2 visible orders"));
        fx(() -> click("Анализ выписки"));
        shot("04-analysis");
        fx(() -> {
            check(game.dayProperty().get()==2 && !game.isFired(),"recovered");
            game.decide(false);
            check(ReleaseChecks.<PixelWindow>field(desktop,"analysis")==null,"client change closes analysis");
        });
        Thread.sleep(650);
        fx(() -> {
            game.decide(true);
            PixelWindow stats=field(desktop,"stats");
            stats.open(field(desktop,"windowLayer"),190,28);
        });
        shot("05-stats");
        fx(() -> click("Неделя"));
        shot("06-week");
        fx(() -> ReleaseChecks.<PixelWindow>field(desktop,"stats").close());
        nextDay();
        fx(() -> { key(KeyCode.S); game.setPaused(true); ((Button)desktop.lookup(".start-button")).fire(); });
        fx(() -> click("Лупа"));
        fx(() -> click("Счёт"));
        shot("07-lens");
        fx(() -> {
            check(game.activeProperty().get().inspection().checked(Inspection.Field.ACCOUNT),"paused lens");
            ReleaseChecks.<PixelWindow>field(desktop,"lens").close();
            game.setPaused(false);
            key(KeyCode.S);
            key(KeyCode.M);
        });
        shot("08-news");
        fx(() -> {
            check(game.messages().stream().filter(m->m.sender()==Sender.NEWS).count()==3,"three days / three orders");
            key(KeyCode.M);
            PixelWindow settings=field(desktop,"settingsWindow");
            settings.open(field(desktop,"settingsLayer"),286,82);
        });
        shot("09-settings");
        fx(() -> click("СОХРАНИТЬ ИГРУ"));
        shot("09-save-name");
        fx(() -> {
            check(game.isPaused(), "save dialog pauses shift");
            ((TextField)desktop.lookup(".save-name")).setText("Перед проверкой");
            click("СОХРАНИТЬ");
        });
        Thread.sleep(600);
        fx(() -> {
            check(!game.isPaused() && game.saves().size()==1, "save and continue");
            game.decide(true);
            game.setPaused(true);
            click("СОХРАНИТЬ ИГРУ");
            click("СОХРАНИТЬ");
        });
        Thread.sleep(550);
        fx(() -> {
            check(game.isPaused() && game.saves().size()==2, "save preserves existing pause");
            game.setPaused(false);
            click("ЗАГРУЗИТЬ ИГРУ");
        });
        shot("09-load");
        fx(() -> {
            click("ЗАГРУЗИТЬ");
            click("ОТМЕНА");
            click("НАЗАД");
            check(!game.isPaused(), "cancel load resumes shift");
            game.setPaused(true);
            click("ЗАГРУЗИТЬ ИГРУ");
            ((ListView<?>)desktop.lookup(".save-list")).getSelectionModel().select(1);
            click("ЗАГРУЗИТЬ");
            click("ЗАГРУЗИТЬ");
        });
        Thread.sleep(550);
        fx(() -> {
            check(!game.isPaused() && game.dayProperty().get()==3 && game.applicationNumberProperty().get()==1
                    && game.activeProperty().get().inspection().checked(Inspection.Field.ACCOUNT), "settings restore inspection");
            check(game.messages().stream().filter(m->m.sender()==Sender.NEWS).count()==3,"no duplicate orders");
            PixelWindow settings=field(desktop,"settingsWindow");
            settings.open(field(desktop,"settingsLayer"),286,82);
        });
        fx(() -> {
            check(ReleaseChecks.<Map<?,?>>field(field(desktop,"wallpaper"),"gallery").size()==7,"7 wallpapers");
            var settings = new SettingsDao(db);
            var sliders = desktop.lookupAll(".slider");
            sliders.forEach(n -> ((Slider)n).setValue(.37));
            check(settings.get("volume","").equals("0.37") && settings.get("effects","").equals("0.37"),"two audio levels stored");
            desktop.lookupAll(".slider").forEach(n -> ((Slider)n).setValue(0));
            check(settings.get("volume","").equals("0.0") && settings.get("effects","").equals("0.0"),"mute");
            ReleaseChecks.<PixelWindow>field(desktop,"settingsWindow").close();
            game.reputationProperty().set(0);
            invoke("endDay");
            check(game.isFired() && !game.isRunning(),"fired at close");
        });
        shot("10-fired");
        fx(() -> {
            desktop.dispose();
            game.shutdown();
            var settings = new SettingsDao(db);
            game = new GameEngine(db);
            desktop = new DesktopView(game, settings, new KeyBindings(settings));
            scene.setRoot(new StackPane(desktop));
            desktop.attach(scene);
            desktop.showIntro();
        });
        shot("11-select-save");
        fx(() -> {
            var saves = (ListView<?>)desktop.lookup(".save-list");
            check(saves.getItems().size() == 2, "startup lists both saves");
            saves.getSelectionModel().select(1);
            click("ЗАГРУЗИТЬ");
        });
        Thread.sleep(550);
        fx(() -> check(game.isRunning() && game.dayProperty().get()==3 && game.isClockRunning()
                && game.activeProperty().get().inspection().checked(Inspection.Field.ACCOUNT), "load at startup"));
    }

    private static void simulateMonth() {
        try (var db = new Database(":memory:")) {
            game = new GameEngine(db);
            try {
                game.newGame();
                game.setPaused(true);
                for (int i=0; i<160; i++) invoke("tick");
                check(game.minuteProperty().get()==0 && game.messages().size()==1, "pause freezes messages");
                game.setPaused(false);
                for (int i=0; i<260; i++) invoke("tick");
                var contacts = game.messages().stream().filter(m -> m.sender()!=Sender.NEWS).toList();
                check(contacts.size()>=2 && contacts.get(0).sender()!=contacts.get(1).sender()
                        && contacts.stream().noneMatch(m -> m.sender()==Sender.BOSS), "timed colleagues");
                for (int[] change : new int[][]{{21,-2},{22,-2},{11,-2},{69,2},{89,2}}) {
                    game.reputationProperty().set(change[0]);
                    try {
                        var method = GameEngine.class.getDeclaredMethod("changeReputation",int.class,String.class,long.class);
                        method.setAccessible(true);
                        method.invoke(game,change[1],"TEST",1L);
                    } catch (Exception e) { throw new RuntimeException(e); }
                }
                var boss = game.messages().stream().filter(m -> m.sender()==Sender.BOSS).toList();
                check(boss.size()==4 && boss.get(0).delta()==-2 && boss.get(3).delta()==2,"boss threshold crossings and cooldown");
                for (int d=1; d<=30; d++) {
                    if (game.dayProperty().get()!=d || !game.isRunning()) throw new AssertionError(d);
                    invoke("endDay");
                    game.beginNextDay();
                }
                check(game.completedDaysProperty().get()==30 && !game.isRunning() && !game.isFired()
                        && game.messages().stream().filter(m -> m.sender()==Sender.NEWS).count()==30,
                        "30 shifts, exactly 30 orders");
            } finally { game.shutdown(); }
        }
    }

    public static void main(String[] args) throws Exception {
        Files.createDirectories(OUT);
        logic();
        Platform.startup(()->{});
        try (var db=new Database(":memory:")) {
            try { fx(ReleaseChecks::simulateMonth); ui(db); }
            finally { fx(() -> {if(desktop!=null) desktop.dispose(); if(game!=null) game.shutdown();}); }
        } finally { Platform.exit(); }
    }
}
