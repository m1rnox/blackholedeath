package com.blackholedeath;

import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * «Без снега»: три встроенных в мод ресурспака (лежат в jar в resourcepacks/…), которые включаются и выключаются из вкладки «Снег».
 * Мод регистрирует их в Fabric API и меняет список выбранных ресурспаков так же, как экран «Ресурспаки» (одна перезагрузка текстур, 2–5 с).
 *
 * Важно: в некоторых сборках чужой мод (например, Moonlight) падает при перезагрузке ресурсов, пока игрок на чужом сервере.
 * Игра тогда снимает ВСЕ ресурспаки (и чужие тоже) и выкидывает в меню. Поэтому:
 *  - выбор из вкладки сначала только запоминается, а применяется, когда это безопасно: в главном меню, в своём мире,
 *    а на сервере с Moonlight (или если в мире уже раз не вышло) сразу после выхода в главное меню;
 *  - перезагрузка запускается ОДИН раз (раньше запускалась два раза подряд);
 *  - если игра всё же откатила ресурспаки, мод запоминает прежний список и вернёт его вместе со снегом в главном меню.
 * Все обращения к игре и Fabric API идут через рефлексию в try/catch: если что-то изменится, игра не упадёт.
 */
final class SnowPacks {
	private SnowPacks() { }

	/** Имена папок пакетов (resourcepacks/<имя>) и подписи в списке ресурспаков. */
	static final String[] NAMES = {"no_snow_cover", "no_snow_blocks", "no_snowfall"};
	static final String[] TITLES = {"Black Hole Death: без снега (слои и снежная трава)", "Black Hole Death: без снега (снежные блоки)",
			"Black Hole Death: без снегопада"};

	private static boolean registered;
	private static String note = "";
	private static final boolean[] cache = new boolean[NAMES.length];
	private static long cacheAt = -1000000L;

	/** Ожидающие изменения: -1 нет, 0 выключить, 1 включить. */
	private static final int[] want = {-1, -1, -1};
	/** Прежний список выбранных ресурспаков, если игра откатила его после неудачной перезагрузки. */
	private static final List<String> restore = new ArrayList<>();
	/** Перезагрузка в мире однажды не удалась: дальше применяем только в главном меню. */
	private static boolean broken;
	private static boolean verifying;
	private static boolean sawOverlay;
	private static int verifyTicks;
	private static boolean appliedInWorld;
	private static List<String> prevSel = new ArrayList<>();
	private static int idle;

	/** Регистрирует пакеты в Fabric API. Вызывается один раз при запуске клиента. */
	static void register() {
		loadState();
		try {
			Optional<ModContainer> mod = FabricLoader.getInstance().getModContainer(BlackHoleDeathClient.MOD_ID);
			if (mod.isEmpty()) {
				note = "не найден контейнер мода";
				return;
			}
			registered = tryRegister(mod.get(), "net.fabricmc.fabric.api.resource.v1.ResourceLoader", "net.fabricmc.fabric.api.resource.v1.pack.PackActivationType",
					"registerBuiltinPack")
					|| tryRegister(mod.get(), "net.fabricmc.fabric.api.resource.ResourceManagerHelper", "net.fabricmc.fabric.api.resource.ResourcePackActivationType",
							"registerBuiltinResourcePack");
			if (!registered) {
				note = "Fabric API не принял ресурспаки";
			}
		} catch (Throwable t) {
			note = "ошибка регистрации: " + t.getClass().getSimpleName();
		}
	}

	private static boolean tryRegister(ModContainer mod, String helperClass, String typeClass, String method) {
		try {
			Class<?> helper = Class.forName(helperClass);
			Class<?> type = Class.forName(typeClass);
			Object normal = null;
			for (Object c : type.getEnumConstants()) {
				if ("NORMAL".equals(c.toString())) {
					normal = c;
				}
			}
			if (normal == null) {
				return false;
			}
			Method m = helper.getMethod(method, Identifier.class, ModContainer.class, Component.class, type);
			boolean ok = false;
			for (int i = 0; i < NAMES.length; i++) {
				Object r = m.invoke(null, Identifier.fromNamespaceAndPath(BlackHoleDeathClient.MOD_ID, NAMES[i]), mod, Component.literal(TITLES[i]), normal);
				ok |= !(r instanceof Boolean) || (Boolean) r;
			}
			return ok;
		} catch (Throwable t) {
			return false;
		}
	}

	// ------------------------------------------------------------------ сохранённое состояние (ожидающие изменения)

	private static Path stateFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("blackholedeath_snow.properties");
	}

	private static void loadState() {
		try {
			Path f = stateFile();
			if (!Files.exists(f)) {
				return;
			}
			Properties p = new Properties();
			try (InputStream in = Files.newInputStream(f)) {
				p.load(in);
			}
			for (int i = 0; i < want.length; i++) {
				String v = p.getProperty("want" + i, "-1").trim();
				want[i] = v.equals("1") ? 1 : v.equals("0") ? 0 : -1;
			}
			broken = Boolean.parseBoolean(p.getProperty("broken", "false").trim());
			restore.clear();
			for (String s : p.getProperty("restore", "").split("\\|")) {
				if (!s.isBlank()) {
					restore.add(s);
				}
			}
		} catch (Throwable ignored) {
			// без сохранённого состояния
		}
	}

	private static void saveState() {
		try {
			Properties p = new Properties();
			for (int i = 0; i < want.length; i++) {
				p.setProperty("want" + i, String.valueOf(want[i]));
			}
			p.setProperty("broken", String.valueOf(broken));
			p.setProperty("restore", String.join("|", restore));
			try (OutputStream os = Files.newOutputStream(stateFile())) {
				p.store(os, "Black Hole Death: снег. Служебный файл, трогать не нужно");
			}
		} catch (Throwable ignored) {
			// не критично
		}
	}

	private static boolean hasWork() {
		if (!restore.isEmpty()) {
			return true;
		}
		for (int w : want) {
			if (w != -1) {
				return true;
			}
		}
		return false;
	}

	private static void clearWork() {
		for (int i = 0; i < want.length; i++) {
			want[i] = -1;
		}
		restore.clear();
		verifying = false;
		saveState();
	}

	// ------------------------------------------------------------------ чтение выбранных ресурспаков игры

	private static Object repo(Minecraft mc) {
		try {
			return Minecraft.class.getMethod("getResourcePackRepository").invoke(mc);
		} catch (Throwable t) {
			for (Method m : Minecraft.class.getMethods()) {
				if (m.getParameterCount() == 0 && "PackRepository".equals(m.getReturnType().getSimpleName())) {
					try {
						return m.invoke(mc);
					} catch (Throwable ignored) {
						return null;
					}
				}
			}
			return null;
		}
	}

	/** Идентификаторы пакетов: сначала через методы, возвращающие строки, затем через объекты пакетов. */
	private static List<String> idsOf(Object repo, String idsMethod, String packsMethod) {
		List<String> out = new ArrayList<>();
		try {
			Object r = repo.getClass().getMethod(idsMethod).invoke(repo);
			if (r instanceof Collection<?> c) {
				for (Object o : c) {
					out.add(String.valueOf(o));
				}
				return out;
			}
		} catch (Throwable ignored) {
			// пробуем второй способ
		}
		try {
			Object r = repo.getClass().getMethod(packsMethod).invoke(repo);
			if (r instanceof Collection<?> c) {
				for (Object o : c) {
					out.add(String.valueOf(o.getClass().getMethod("getId").invoke(o)));
				}
			}
		} catch (Throwable ignored) {
			// список остаётся пустым
		}
		return out;
	}

	private static String findId(Object repo, int i) {
		List<String> avail = idsOf(repo, "getAvailableIds", "getAvailablePacks");
		for (String id : avail) {
			if (id.endsWith(":" + NAMES[i]) || id.endsWith("/" + NAMES[i]) || id.equals(NAMES[i])) {
				return id;
			}
		}
		for (String id : avail) {
			if (id.contains(NAMES[i])) {
				return id;
			}
		}
		return null;
	}

	private static boolean read(int i) {
		try {
			Minecraft mc = Minecraft.getInstance();
			Object repo = mc == null ? null : repo(mc);
			if (repo == null) {
				return false;
			}
			String id = findId(repo, i);
			return id != null && idsOf(repo, "getSelectedIds", "getSelectedPacks").contains(id);
		} catch (Throwable t) {
			return false;
		}
	}

	/** Включён ли пакет i: пока есть ожидающее изменение, показываем его, иначе читаем из выбранных ресурспаков игры (кэш 0,3 с). */
	static boolean isOn(int i) {
		if (want[i] != -1) {
			return want[i] == 1;
		}
		long now = System.currentTimeMillis();
		if (now - cacheAt > 300L) {
			for (int k = 0; k < NAMES.length; k++) {
				cache[k] = read(k);
			}
			cacheAt = now;
		}
		return cache[i];
	}

	static boolean allOn() {
		for (int i = 0; i < NAMES.length; i++) {
			if (!isOn(i)) {
				return false;
			}
		}
		return true;
	}

	static void toggle(int i) {
		set(new int[] {i}, !isOn(i));
	}

	static void setAll(boolean on) {
		set(new int[] {0, 1, 2}, on);
	}

	/** Запоминает выбор. Сама перезагрузка делается в {@link #tick}, когда это безопасно. */
	static void set(int[] which, boolean on) {
		for (int i : which) {
			want[i] = on ? 1 : 0;
		}
		note = "";
		saveState();
	}

	// ------------------------------------------------------------------ применение

	/** Мод Moonlight (и подобные) ломают перезагрузку ресурсов, пока игрок на чужом сервере. */
	private static boolean moonlight() {
		try {
			return FabricLoader.getInstance().isModLoaded("moonlight");
		} catch (Throwable t) {
			return false;
		}
	}

	private static boolean busyScreen(Minecraft mc) {
		if (mc.screen == null) {
			return false;
		}
		String n = mc.screen.getClass().getSimpleName();
		return n.contains("Connect") || n.contains("Load") || n.contains("Progress") || n.contains("Receiving") || n.contains("Message")
				|| n.contains("Saving");
	}

	/** Можно ли прямо сейчас запускать перезагрузку ресурсов, не рискуя выбросить игрока в меню. */
	private static boolean canReloadNow(Minecraft mc) {
		if (mc.level == null) {
			return true;
		}
		if (broken) {
			return false;
		}
		if (mc.isLocalServer()) {
			return true;
		}
		return !moonlight();
	}

	/** На этом сервере изменения применятся только после выхода в главное меню. */
	static boolean limited() {
		try {
			Minecraft mc = Minecraft.getInstance();
			if (mc == null || mc.level == null) {
				return false;
			}
			return !canReloadNow(mc);
		} catch (Throwable t) {
			return false;
		}
	}

	/** Вызывается каждый тик клиента. Применяет ожидающие изменения, когда безопасно, и проверяет результат. */
	static void tick(Minecraft mc) {
		try {
			if (mc == null) {
				return;
			}
			boolean overlay = mc.getOverlay() != null;
			if (verifying) {
				verifyTicks++;
				if (overlay) {
					sawOverlay = true;
				} else if (sawOverlay || verifyTicks > 60) {
					verify(mc);
				}
				return;
			}
			if (!hasWork()) {
				idle = 0;
				return;
			}
			if (overlay) {
				return;
			}
			boolean inWorld = mc.level != null;
			if (inWorld || mc.getConnection() != null || busyScreen(mc)) {
				idle = 0;
			} else {
				idle++;
			}
			if (!canReloadNow(mc)) {
				return;
			}
			if (!inWorld && idle < 20) {
				return;
			}
			apply(mc, inWorld);
		} catch (Throwable t) {
			note = "сбой (" + t.getClass().getSimpleName() + "), включите в Ресурспаках";
			clearWork();
		}
	}

	private static void apply(Minecraft mc, boolean inWorld) throws Exception {
		Object repo = repo(mc);
		if (repo == null) {
			note = "не найден список ресурспаков игры";
			clearWork();
			return;
		}
		List<String> cur = idsOf(repo, "getSelectedIds", "getSelectedPacks");
		List<String> sel = new ArrayList<>(restore.isEmpty() ? cur : restore);
		for (int i = 0; i < NAMES.length; i++) {
			if (want[i] == -1) {
				continue;
			}
			String id = findId(repo, i);
			if (id == null) {
				note = "пакет " + NAMES[i] + " не найден, включите в Ресурспаках";
				want[i] = -1;
				continue;
			}
			if (want[i] == 1) {
				if (!sel.contains(id)) {
					sel.add(id);
				}
			} else {
				sel.remove(id);
			}
		}
		if (sel.equals(cur)) {
			clearWork();
			return;
		}
		prevSel = new ArrayList<>(cur);
		appliedInWorld = inWorld;
		repo.getClass().getMethod("setSelected", Collection.class).invoke(repo, sel);
		cacheAt = -1000000L;
		try {
			Object opts = Minecraft.class.getField("options").get(mc);
			for (Method m : opts.getClass().getMethods()) {
				if ("updateResourcePacks".equals(m.getName()) && m.getParameterCount() == 1) {
					// сама сохраняет настройки и, если список изменился, запускает перезагрузку
					m.invoke(opts, repo);
					break;
				}
			}
		} catch (Throwable ignored) {
			// выбор действует до перезапуска игры, но не сохранится в настройках игры
		}
		if (mc.getOverlay() == null) {
			mc.reloadResourcePacks();
		}
		verifying = true;
		sawOverlay = false;
		verifyTicks = 0;
		note = "";
	}

	/** Проверяет, что после перезагрузки пакеты остались выбранными (иначе игра откатила выбор из-за ошибки). */
	private static void verify(Minecraft mc) {
		verifying = false;
		Object repo = repo(mc);
		if (repo == null) {
			clearWork();
			return;
		}
		List<String> now = idsOf(repo, "getSelectedIds", "getSelectedPacks");
		boolean ok = true;
		for (int i = 0; i < NAMES.length; i++) {
			if (want[i] == -1) {
				continue;
			}
			String id = findId(repo, i);
			if (id != null && now.contains(id) != (want[i] == 1)) {
				ok = false;
			}
		}
		if (ok) {
			note = "";
			clearWork();
			return;
		}
		if (appliedInWorld) {
			// в мире не вышло (игра откатила все ресурспаки): повторим в главном меню и вернём прежние пакеты игрока
			broken = true;
			restore.clear();
			restore.addAll(prevSel);
			saveState();
			note = "в мире перезагрузка не вышла, применится в главном меню";
		} else {
			note = "не вышло и в меню, включите в Настройки → Ресурспаки";
			clearWork();
		}
	}

	static String statusLine() {
		String t;
		if (!registered) {
			t = "Пакеты не подключены" + (note.isEmpty() ? "." : ": " + note + ".");
		} else if (!note.isEmpty()) {
			t = "Внимание: " + note + ".";
		} else if (hasWork()) {
			t = limited() ? "Ждёт выхода в главное меню: там перезагрузка безопасна." : "Применяется…";
		} else {
			t = "Пакеты подключены.";
		}
		return t.length() > 86 ? t.substring(0, 85) + "…" : t;
	}

	/** Вторая строка подсказки на вкладке: зависит от того, где игрок сейчас. */
	static String hintLine() {
		if (limited()) {
			return moonlight() && !broken ? "На сервере с Moonlight перезагрузка ломается: снег уберётся, когда выйдете в меню."
					: "В мире перезагрузка не выходит: снег уберётся, когда выйдете в главное меню.";
		}
		return "Выбор запоминает игра. Те же пакеты есть в «Настройки → Ресурспаки».";
	}
}
