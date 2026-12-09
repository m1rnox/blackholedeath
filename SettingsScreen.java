package com.blackholedeath;

import java.util.function.Supplier;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Меню настроек эффектов (клавиша I). */
public class SettingsScreen extends Screen {
	private static int tab = 0;
	private static final String[] TABS = {"Смерть", "Обводка", "Спина", "Прыжок", "Скин/FPS"};

	public SettingsScreen() {
		super(Component.literal("Настройки эффектов"));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected void init() {
		build();
	}

	private void build() {
		this.clearWidgets();
		int cx = this.width / 2;

		int tw = 84;
		int x0 = cx - (TABS.length * (tw + 4)) / 2;
		for (int i = 0; i < TABS.length; i++) {
			final int idx = i;
			String label = (i == tab) ? "[ " + TABS[i] + " ]" : TABS[i];
			this.addRenderableWidget(Button.builder(Component.literal(label), b -> {
				tab = idx;
				build();
			}).bounds(x0 + i * (tw + 4), 30, tw, 20).build());
		}

		int w = 280;
		int x = cx - w / 2;
		int y = 64;
		int step = 24;

		switch (tab) {
			case 0 -> {
				row(x, y, w, () -> "Эффект смерти: " + Settings.death.label,
						() -> Settings.death = Settings.next(Settings.death, Settings.Death.values()));
				row(x, y + step, w, () -> "Для кого: " + (Settings.onlyMyKills ? "только мои убийства" : "все мобы"),
						() -> Settings.onlyMyKills = !Settings.onlyMyKills);
				row(x, y + step * 2, w, () -> "Звук: " + (Settings.sound ? "вкл" : "выкл"),
						() -> Settings.sound = !Settings.sound);
				row(x, y + step * 3, w, () -> "Чёрная дыра, размер: x" + Settings.holeScale,
						() -> Settings.holeScale = Settings.next(Settings.holeScale, Settings.SIZES));
				row(x, y + step * 4, w, () -> "Чёрная дыра, затемнение экрана: " + Math.round(Settings.darkness * 100) + "%",
						() -> Settings.darkness = Settings.next(Settings.darkness, Settings.DARK));
				row(x, y + step * 5, w, () -> "Чёрная дыра, молний: " + Settings.bolts,
						() -> Settings.bolts = Settings.next(Settings.bolts, Settings.BOLTS));
			}
			case 1 -> {
				row(x, y, w, () -> "Радужные шляпы на мобах: " + (Settings.hats ? "вкл" : "выкл"),
						() -> Settings.hats = !Settings.hats);
				row(x, y + step, w, () -> "Обводка игрока: " + Settings.aura.label,
						() -> Settings.aura = Settings.next(Settings.aura, Settings.Aura.values()));
				row(x, y + step * 2, w, () -> "Цвет обводки: " + Settings.COLOR_NAMES[Settings.auraColor % Settings.COLOR_NAMES.length],
						() -> Settings.auraColor = (Settings.auraColor + 1) % Settings.COLOR_NAMES.length);
				row(x, y + step * 3, w, () -> "Яркость обводки: " + Math.round(Settings.auraBright * 100) + "%",
						() -> Settings.auraBright = Settings.next(Settings.auraBright, Settings.LEVELS));
				row(x, y + step * 4, w, () -> "Размер обводки: x" + Settings.auraSize,
						() -> Settings.auraSize = Settings.next(Settings.auraSize, Settings.SIZES));
			}
			case 2 -> {
				row(x, y, w, () -> "На спине: " + Settings.back.label,
						() -> Settings.back = Settings.next(Settings.back, Settings.Back.values()));
				row(x, y + step, w, () -> "Цвет: " + (Settings.backColor == 0 ? "оригинальный" : Settings.COLOR_NAMES[(Settings.backColor - 1) % Settings.COLOR_NAMES.length]),
						() -> Settings.backColor = (Settings.backColor + 1) % (Settings.COLOR_NAMES.length + 1));
				row(x, y + step * 2, w, () -> "Яркость: " + Math.round(Settings.backBright * 100) + "%",
						() -> Settings.backBright = Settings.next(Settings.backBright, Settings.LEVELS));
				row(x, y + step * 3, w, () -> "Размер: x" + Settings.backSize,
						() -> Settings.backSize = Settings.next(Settings.backSize, Settings.SIZES));
			}
			case 3 -> {
				row(x, y, w, () -> "Круг при приземлении: " + Settings.jump.label,
						() -> Settings.jump = Settings.next(Settings.jump, Settings.Jump.values()));
				row(x, y + step, w, () -> "Цвет: " + Settings.COLOR_NAMES[Settings.jumpColor % Settings.COLOR_NAMES.length]
								+ (Settings.jump == Settings.Jump.SATAN ? " (круг сатаны всегда красный)" : ""),
						() -> Settings.jumpColor = (Settings.jumpColor + 1) % Settings.COLOR_NAMES.length);
				row(x, y + step * 2, w, () -> "Яркость: " + Math.round(Settings.jumpBright * 100) + "%",
						() -> Settings.jumpBright = Settings.next(Settings.jumpBright, Settings.LEVELS));
				row(x, y + step * 3, w, () -> "Размер (макс. 1.3 блока): x" + Settings.jumpSize,
						() -> Settings.jumpSize = Settings.next(Settings.jumpSize, Settings.SIZES));
			}
			default -> {
				row(x, y, w, () -> "Скин: " + Settings.skin.label,
						() -> Settings.skin = Settings.next(Settings.skin, Settings.Skin.values()));
				row(x, y + step, w, () -> "Качество графики: " + Settings.QUALITY_NAMES[Settings.quality],
						() -> Settings.quality = (Settings.quality + 1) % 3);
			}
		}

		this.addRenderableWidget(Button.builder(Component.literal("Готово"), b -> this.onClose())
				.bounds(cx - 60, this.height - 30, 120, 20).build());
	}

	private void row(int x, int y, int w, Supplier<String> label, Runnable onClick) {
		Button btn = Button.builder(Component.literal(label.get()), b -> {
			onClick.run();
			b.setMessage(Component.literal(label.get()));
			Settings.save();
		}).bounds(x, y, w, 20).build();
		this.addRenderableWidget(btn);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		String title = "Настройки эффектов";
		graphics.text(this.font, title, this.width / 2 - this.font.width(title) / 2, 12, 0xFFFFFFFF, true);
		String hint = tab == 4
				? "Скин виден только вам. Низкое качество = меньше FPS-нагрузки от эффектов."
				: "Нажимайте на пункты, чтобы переключать значения.";
		graphics.text(this.font, hint, this.width / 2 - this.font.width(hint) / 2, this.height - 48, 0xFFAAAAAA, true);
	}
}
