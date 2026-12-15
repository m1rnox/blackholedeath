package com.blackholedeath;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * «Без снега»: три встроенных в мод ресурспака (лежат в jar в resourcepacks/…), которые включаются и выключаются из вкладки «Снег».
 * Мод только регистрирует их в Fabric API и меняет список выбранных ресурспаков, как это делает экран «Ресурспаки» (с перезагрузкой
 * текстур, 2–5 секунд). Состояние хранит сама игра (options.txt), поэтому переключатель всегда показывает то, что реально включено.
 * Все обращения к игре и Fabric API идут через рефлексию в try/catch: если в какой-то версии названия изменятся, игра не упадёт,
 * а пакеты можно включить вручную в «Настройки → Ресурспаки».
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

	/** Регистрирует пакеты в Fabric API. Вызывается один раз при запуске клиента. */
	static void register() {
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

	// ------------------------------------------------------------------ чтение и переключение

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

	/** Включён ли пакет i (читается из выбранных ресурспаков игры; кэш на 0,3 с, чтобы не дёргать рефлексию каждый кадр). */
	static boolean isOn(int i) {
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

	/** Включает или выключает пакеты и перезагружает ресурсы (как кнопка «Готово» на экране ресурспаков). */
	static void set(int[] which, boolean on) {
		try {
			Minecraft mc = Minecraft.getInstance();
			Object repo = mc == null ? null : repo(mc);
			if (repo == null) {
				note = "не найден список ресурспаков игры";
				return;
			}
			List<String> sel = idsOf(repo, "getSelectedIds", "getSelectedPacks");
			boolean changed = false;
			for (int i : which) {
				String id = findId(repo, i);
				if (id == null) {
					note = "пакет " + NAMES[i] + " не найден, включите в Ресурспаках";
					continue;
				}
				if (on && !sel.contains(id)) {
					sel.add(id);
					changed = true;
				} else if (!on && sel.contains(id)) {
					sel.remove(id);
					changed = true;
				}
			}
			if (!changed) {
				return;
			}
			repo.getClass().getMethod("setSelected", Collection.class).invoke(repo, sel);
			cacheAt = -1000000L;
			try {
				Object opts = Minecraft.class.getField("options").get(mc);
				for (Method m : opts.getClass().getMethods()) {
					if ("updateResourcePacks".equals(m.getName()) && m.getParameterCount() == 1) {
						m.invoke(opts, repo);
						break;
					}
				}
			} catch (Throwable ignored) {
				// выбор действует до перезапуска игры, но не сохранится в настройках игры
			}
			Minecraft.class.getMethod("reloadResourcePacks").invoke(mc);
			note = "";
		} catch (Throwable t) {
			note = "не вышло (" + t.getClass().getSimpleName() + "), включите в Ресурспаках";
		}
	}

	static String statusLine() {
		String t;
		if (!registered) {
			t = "Пакеты не подключены" + (note.isEmpty() ? "." : ": " + note + ".");
		} else {
			t = note.isEmpty() ? "Пакеты подключены." : "Ошибка: " + note + ".";
		}
		return t.length() > 86 ? t.substring(0, 85) + "…" : t;
	}
}
