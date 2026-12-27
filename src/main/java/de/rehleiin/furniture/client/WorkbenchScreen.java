package de.rehleiin.furniture.client;

import de.rehleiin.furniture.CozyFurniture;
import de.rehleiin.furniture.CraftPayload;
import de.rehleiin.furniture.LookPayload;
import de.rehleiin.furniture.Piece;
import de.rehleiin.furniture.PieceEntity;
import de.rehleiin.furniture.Price;
import de.rehleiin.furniture.Spot;
import de.rehleiin.furniture.SuppliesPayload;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/** Every piece from the CIT packs, with a search, shelves to browse and a large view of the chosen one. */
public class WorkbenchScreen extends Screen {
    private static final Identifier WOOD = Identifier.withDefaultNamespace("textures/block/spruce_planks.png");
    private static final String SYNONYMS = "rehleiin_furniture.search.synonyms";
    private static final int MARGIN = 8;
    private static final int GAP = 6;
    private static final int LIST_WIDTH = 96;
    private static final int SIDE_WIDTH = 116;
    private static final int SEARCH_HEIGHT = 16;
    private static final int CELL = 24;
    private static final float ICON_SCALE = 1.25F;
    private static final int BUTTON = 20;
    private static final int FOOTER = 13;
    private static final int SWITCH = 18;
    /** The least width for the search next to a switch with its name. */
    private static final int SEARCH_WIDTH = 110;
    private static final int CHEST_LINE = 9;
    /** How often to ask for the materials, in ticks. */
    private static final int LOOK_INTERVAL = 10;
    private static final int EDGE = 0xFF1C120A;
    private static final int KNOB = 0xFFE8D4B0;
    private static final int ON = 0xFF7FA650;
    private static final int OFF = 0xFF6B5844;
    private static final int DARK = 0xC0241810;
    private static final int GRID = 0xB08A7050;
    private static final int PALE = 0x40FFE8C8;
    private static final int CHOSEN = 0x80FFD890;
    private static final int TEXT = 0xFFFFF4E0;
    private static final int FAINT = 0xFFC8B49A;
    private static final int LACKING = 0xFFFF8A7A;
    /** How long new models may be read for each picture, in nanoseconds, so that scrolling stays smooth. */
    private static final long LOADING_TIME = 6_000_000L;
    private static final float SPIN = 0.6F;
    private static final float LEAN = 22.0F;

    /** Kept for the next time the workbench is opened. */
    private static @Nullable Category category;
    private static String query = "";
    private static boolean onlyCraftable;
    private static double scroll;
    private static @Nullable String chosenModel;

    private final BlockPos workbench;
    private final Map<String, List<String>> synonyms = new HashMap<>();
    private final Map<String, ItemStack> stacks = new HashMap<>();
    private SuppliesPayload supplies = SuppliesPayload.NONE;
    /** Before the first answer from the server, nothing would look craftable. */
    private boolean isCounted;
    private int untilLook;
    private List<Catalog.Entry> shown = List.of();
    private @Nullable List<Catalog.Entry> source;
    private Catalog.@Nullable Entry chosen;
    private @Nullable PieceEntity model;
    private float angle = 30.0F;
    private boolean turning;
    private boolean scrolling;
    private Button craft;
    private EditBox search;
    private int left;
    private int top;
    private int right;
    private int bottom;

    public WorkbenchScreen(BlockPos workbench) {
        super(Component.translatable("block.rehleiin_furniture.workbench"));
        this.workbench = workbench;
        // Only languages that need it have this text, the names in the packs are English.
        for (String entry : I18n.get(SYNONYMS).split(";")) {
            String[] parts = entry.split("=");
            if (parts.length == 2) {
                synonyms.put(parts[0].trim(), List.of(parts[1].trim().split(",")));
            }
        }
    }

    @Override
    protected void init() {
        int panelWidth = Math.min(width - 2 * MARGIN, 520);
        int panelHeight = Math.min(height - 2 * MARGIN, 320);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        right = left + panelWidth;
        bottom = top + panelHeight;
        search = addRenderableWidget(new EditBox(font, gridLeft(), top + GAP, switchLeft() - GAP - gridLeft(), SEARCH_HEIGHT,
                Component.translatable("rehleiin_furniture.search")));
        search.setHint(Component.translatable("rehleiin_furniture.search"));
        search.setValue(query);
        search.setResponder(text -> {
            query = text;
            scroll = 0.0;
            filter();
        });
        craft = addRenderableWidget(Button.builder(Component.translatable("rehleiin_furniture.craft"), button -> craft())
                .bounds(sideLeft(), bottom - GAP - BUTTON, SIDE_WIDTH, BUTTON).build());
        filter();
    }

    private int gridLeft() {
        return left + GAP + LIST_WIDTH + GAP;
    }

    private int gridRight() {
        return sideLeft() - GAP;
    }

    private int gridTop() {
        return top + GAP + SEARCH_HEIGHT + 4;
    }

    private int gridBottom() {
        return bottom - GAP - FOOTER;
    }

    private Component switchLabel() {
        return Component.translatable("rehleiin_furniture.only_craftable");
    }

    private boolean hasLabel() {
        return gridRight() - gridLeft() > SEARCH_WIDTH + GAP + switchWidth(true);
    }

    private int switchLeft() {
        return gridRight() - switchWidth(hasLabel());
    }

    private int switchWidth(boolean labelled) {
        return SWITCH + 6 + (labelled ? font.width(switchLabel()) + 4 : 0);
    }

    private boolean isOverSwitch(double x, double y) {
        return x >= switchLeft() && x < gridRight() && y >= top + GAP && y < top + GAP + SEARCH_HEIGHT;
    }

    private int inChests(Catalog.Entry entry) {
        return Price.affordable(supplies.stored(), entry.material());
    }

    private int carried(Catalog.Entry entry) {
        return Price.affordable(supplies.carried(), entry.material());
    }

    void show(SuppliesPayload supplies) {
        if (isCounted && supplies.equals(this.supplies)) {
            return;
        }
        isCounted = true;
        this.supplies = supplies;
        if (onlyCraftable) {
            // The chosen piece stays, so that the next click on the button does not make a different one.
            Catalog.Entry before = chosen;
            filter();
            choose(before == null ? chosen : before);
        }
    }

    private boolean affordable(Catalog.Entry entry) {
        return minecraft.player.hasInfiniteMaterials() || carried(entry) + inChests(entry) > 0;
    }

    private void switchAndFooter(GuiGraphicsExtractor out, int mouseX, int mouseY) {
        int x = switchLeft();
        int y = top + GAP;
        boolean hovered = isOverSwitch(mouseX, mouseY);
        out.fill(x, y, gridRight(), y + SEARCH_HEIGHT, DARK);
        if (hovered) {
            out.outline(x, y, gridRight() - x, SEARCH_HEIGHT, CHOSEN);
        }
        int knob = gridRight() - 3 - SWITCH;
        out.fill(knob, y + 4, knob + SWITCH, y + 12, EDGE);
        out.fill(knob + 1, y + 5, knob + SWITCH - 1, y + 11, onlyCraftable ? ON : OFF);
        int at = onlyCraftable ? knob + SWITCH - 8 : knob;
        out.fill(at, y + 3, at + 8, y + 13, EDGE);
        out.fill(at + 1, y + 4, at + 7, y + 12, KNOB);
        if (hasLabel()) {
            out.text(font, switchLabel(), x + 3, y + 4, onlyCraftable ? TEXT : FAINT);
        } else if (hovered) {
            out.setTooltipForNextFrame(switchLabel(), mouseX, mouseY);
        }
        int line = gridBottom() + 3;
        out.fill(gridLeft(), gridBottom(), gridRight(), bottom - GAP, DARK);
        if (supplies.chests() > 0) {
            out.pose().pushMatrix();
            out.pose().translate(gridLeft() + 3, gridBottom() + 1);
            out.pose().scale(0.6875F);
            out.fakeItem(Items.CHEST.getDefaultInstance(), 0, 0);
            out.pose().popMatrix();
            out.text(font, Component.translatable(supplies.chests() == 1 ? "rehleiin_furniture.chest" : "rehleiin_furniture.chests", supplies.chests()), gridLeft() + 17, line, TEXT);
        }
        Component count = Component.translatable("rehleiin_furniture.pieces", shown.size());
        out.text(font, count, gridRight() - 4 - font.width(count), line, FAINT);
    }

    private int sideLeft() {
        return right - GAP - SIDE_WIDTH;
    }

    private int columns() {
        return Math.max(1, (gridRight() - gridLeft() - 6) / CELL);
    }

    private int rowHeight() {
        return Math.min(18, (bottom - top - 2 * GAP) / (Category.values().length + 1));
    }

    private double maxScroll() {
        int rows = Mth.positiveCeilDiv(shown.size(), columns());
        return Math.max(0, rows * CELL - (gridBottom() - gridTop()));
    }

    private void filter() {
        source = Catalog.entries();
        String[] terms = query.toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<Catalog.Entry> found = new ArrayList<>();
        for (Catalog.Entry entry : source) {
            // Clothes and tools only show up on their own shelf or in a search.
            Category shelf = Catalog.category(entry);
            boolean onShelf = category == null ? shelf != Category.WEARABLES || !query.isBlank() : shelf == category;
            if (onShelf && (!onlyCraftable || !isCounted || affordable(entry)) && matches(entry, terms)) {
                found.add(entry);
            }
        }
        shown = found;
        scroll = Mth.clamp(scroll, 0.0, maxScroll());
        choose(shown.stream().filter(entry -> entry.piece().model().equals(chosenModel)).findFirst()
                .orElse(shown.isEmpty() ? null : shown.getFirst()));
    }

    private boolean matches(Catalog.Entry entry, String[] terms) {
        for (String term : terms) {
            if (!entry.search().contains(term) && (term.length() < 3 || synonyms.entrySet().stream()
                    .noneMatch(synonym -> synonym.getKey().startsWith(term) && synonym.getValue().stream().anyMatch(entry.search()::contains)))) {
                return false;
            }
        }
        return true;
    }

    private void choose(Catalog.@Nullable Entry entry) {
        if (entry == chosen) {
            return;
        }
        chosen = entry;
        chosenModel = entry == null ? null : entry.piece().model();
        model = entry == null || minecraft.level == null ? null
                : new PieceEntity(minecraft.level, stack(entry), new Spot(Vec3.ZERO, 0, Spot.Pose.STANDING));
    }

    private ItemStack stack(Catalog.Entry entry) {
        return stacks.computeIfAbsent(entry.piece().model(), key -> {
            ItemStack stack = new ItemStack(CozyFurniture.PIECE_ITEM);
            stack.set(CozyFurniture.PIECE, entry.piece());
            return stack;
        });
    }

    private void craft() {
        if (chosen != null) {
            int count = minecraft.hasShiftDown() ? 16 : 1;
            ClientPlayNetworking.send(new CraftPayload(workbench, chosen.piece(), chosen.material(), count));
        }
    }

    @Override
    public void tick() {
        LocalPlayer player = minecraft.player;
        if (player == null || !player.isAlive() || !player.level().getBlockState(workbench).is(CozyFurniture.WORKBENCH)
                || !player.isWithinBlockInteractionRange(workbench, 4.0)) {
            onClose();
            return;
        }
        if (source != Catalog.entries()) {
            stacks.clear();
            chosen = null;
            filter();
        }
        if (--untilLook <= 0) {
            untilLook = LOOK_INTERVAL;
            ClientPlayNetworking.send(new LookPayload(workbench));
        }
        craft.active = chosen != null && affordable(chosen);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor out, int mouseX, int mouseY, float partialTicks) {
        super.extractBackground(out, mouseX, mouseY, partialTicks);
        out.enableScissor(left, top, right, bottom);
        for (int x = left; x < right; x += 16) {
            for (int y = top; y < bottom; y += 16) {
                out.blit(RenderPipelines.GUI_TEXTURED, WOOD, x, y, 0.0F, 0.0F, 16, 16, 16, 16);
            }
        }
        out.disableScissor();
        out.outline(left, top, right - left, bottom - top, 0xFF1C120A);
        out.outline(left + 1, top + 1, right - left - 2, bottom - top - 2, PALE);
        out.fill(left + GAP, top + GAP, left + GAP + LIST_WIDTH, bottom - GAP, DARK);
        out.fill(gridLeft(), gridTop(), gridRight(), gridBottom(), GRID);
        out.fill(sideLeft(), top + GAP, sideLeft() + SIDE_WIDTH, craft.getY() - 4, DARK);
        out.fill(sideLeft(), top + GAP, sideLeft() + SIDE_WIDTH, previewBottom(), GRID);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor out, int mouseX, int mouseY, float partialTicks) {
        super.extractRenderState(out, mouseX, mouseY, partialTicks);
        categories(out, mouseX, mouseY);
        grid(out, mouseX, mouseY);
        switchAndFooter(out, mouseX, mouseY);
        if (chosen != null) {
            details(out, chosen, partialTicks);
        }
    }

    private void categories(GuiGraphicsExtractor out, int mouseX, int mouseY) {
        int height = rowHeight();
        for (int i = 0; i <= Category.values().length; i++) {
            Category row = i == 0 ? null : Category.values()[i - 1];
            int y = top + GAP + i * height;
            boolean hovered = mouseX >= left + GAP && mouseX < left + GAP + LIST_WIDTH && mouseY >= y && mouseY < y + height;
            if (row == category || hovered) {
                out.fill(left + GAP, y, left + GAP + LIST_WIDTH, y + height, row == category ? CHOSEN : PALE);
            }
            ItemStack icon = row == null ? CozyFurniture.WORKBENCH_ITEM.getDefaultInstance() : row.icon();
            out.pose().pushMatrix();
            out.pose().translate(left + GAP + 3, y + (height - 12) / 2.0F);
            out.pose().scale(0.75F);
            out.fakeItem(icon, 0, 0);
            out.pose().popMatrix();
            out.text(font, row == null ? Component.translatable("rehleiin_furniture.category.all") : row.title(),
                    left + GAP + 19, y + (height - 8) / 2, TEXT);
        }
    }

    private void grid(GuiGraphicsExtractor out, int mouseX, int mouseY) {
        if (shown.isEmpty()) {
            Component text = Component.translatable(Catalog.entries().isEmpty() ? "rehleiin_furniture.no_packs"
                    : onlyCraftable ? "rehleiin_furniture.nothing_craftable" : "rehleiin_furniture.nothing_found");
            out.textWithWordWrap(font, text, gridLeft() + GAP, gridTop() + GAP, gridRight() - gridLeft() - 2 * GAP, TEXT);
            return;
        }
        int columns = columns();
        long end = System.nanoTime() + LOADING_TIME;
        out.enableScissor(gridLeft(), gridTop(), gridRight(), gridBottom());
        int first = (int) (scroll / CELL) * columns;
        for (int i = first; i < shown.size(); i++) {
            int x = gridLeft() + 1 + i % columns * CELL;
            int y = gridTop() + i / columns * CELL - (int) scroll;
            if (y >= gridBottom()) {
                break;
            }
            Catalog.Entry entry = shown.get(i);
            boolean hovered = entry == at(mouseX, mouseY);
            if (entry == chosen || hovered) {
                out.fill(x, y, x + CELL, y + CELL, entry == chosen ? CHOSEN : PALE);
            }
            if (!Catalog.isLoaded(entry.piece()) && System.nanoTime() < end) {
                Catalog.model(entry.piece());
            }
            // Icons are kept once they are drawn, so an empty one must not be drawn at all.
            if (Catalog.isLoaded(entry.piece())) {
                float inset = (CELL - 16 * ICON_SCALE) / 2.0F;
                out.pose().pushMatrix();
                out.pose().translate(x + inset, y + inset);
                out.pose().scale(ICON_SCALE);
                out.fakeItem(stack(entry), 0, 0);
                out.pose().popMatrix();
            }
            if (hovered) {
                out.setTooltipForNextFrame(Component.literal(entry.piece().name()), mouseX, mouseY);
            }
        }
        out.disableScissor();
        if (maxScroll() > 0.0) {
            int track = gridBottom() - gridTop();
            int size = Math.max(12, (int) (track * track / (maxScroll() + track)));
            int y = gridTop() + (int) ((track - size) * scroll / maxScroll());
            out.fill(gridRight() - 4, y, gridRight() - 1, y + size, CHOSEN);
        }
    }

    private Catalog.@Nullable Entry at(double mouseX, double mouseY) {
        int columns = columns();
        double x = mouseX - gridLeft() - 1;
        if (x < 0 || x >= columns * CELL || mouseY < gridTop() || mouseY >= gridBottom()) {
            return null;
        }
        int index = (int) ((mouseY - gridTop() + (int) scroll) / CELL) * columns + (int) (x / CELL);
        return index < shown.size() ? shown.get(index) : null;
    }

    private void details(GuiGraphicsExtractor out, Catalog.Entry entry, float partialTicks) {
        int x0 = sideLeft();
        int x1 = x0 + SIDE_WIDTH;
        int y0 = top + GAP;
        int y1 = previewBottom();
        Piece piece = entry.piece();
        if (!turning) {
            angle += SPIN * minecraft.getDeltaTracker().getRealtimeDeltaTicks();
        }
        if (model != null) {
            EntityRenderState state = minecraft.getEntityRenderDispatcher().getRenderer(model).createRenderState(model, 1.0F);
            state.lightCoords = LightCoordsUtil.FULL_BRIGHT;
            state.shadowPieces.clear();
            float across = (float) Math.hypot(piece.width(), piece.depth()) / 16.0F;
            float up = piece.height() / 16.0F + across * Mth.sin(LEAN * Mth.DEG_TO_RAD);
            float scale = Math.min(64.0F, 0.9F * Math.min((x1 - x0) / across, (y1 - y0) / up));
            Quaternionf rotation = new Quaternionf().rotationZ(Mth.PI).rotateX(LEAN * -Mth.DEG_TO_RAD).rotateY(angle * Mth.DEG_TO_RAD);
            Vector3f middle = rotation.transform(new Vector3f(0.0F, piece.height() / 32.0F, 0.0F)).negate();
            out.entity(state, scale, middle, rotation, null, x0, y0, x1, y1);
        }
        int y = y1 + 2;
        for (FormattedCharSequence line : font.split(Component.literal(piece.name()), SIDE_WIDTH - 8).stream().limit(2).toList()) {
            out.text(font, line, x0 + 4, y, TEXT);
            y += 9;
        }
        out.text(font, font.plainSubstrByWidth(entry.pack(), SIDE_WIDTH - 8), x0 + 4, y + 1, FAINT);
        int priceY = craft.getY() - 24 - chestLine();
        LocalPlayer player = minecraft.player;
        ItemStack price = Price.of(entry.material()).getDefaultInstance();
        Component name = Price.isAnyPlanks(entry.material()) ? Component.translatable("rehleiin_furniture.any_planks") : price.getHoverName();
        out.fakeItem(price, x0 + 4, priceY);
        boolean free = player.hasInfiniteMaterials();
        int owned = carried(entry);
        out.text(font, font.plainSubstrByWidth("1 " + name.getString(), SIDE_WIDTH - 24), x0 + 24, priceY, TEXT);
        out.text(font, free ? Component.translatable("rehleiin_furniture.free") : Component.translatable("rehleiin_furniture.owned", owned),
                x0 + 24, priceY + 9, free || owned > 0 || inChests(entry) > 0 ? FAINT : LACKING);
        if (!free && supplies.chests() > 0) {
            int more = inChests(entry);
            out.text(font, Component.translatable("rehleiin_furniture.in_chests", more), x0 + 24, priceY + 18, more > 0 ? FAINT : LACKING);
        }
    }

    private int chestLine() {
        return supplies.chests() > 0 ? CHEST_LINE : 0;
    }

    private int previewBottom() {
        return craft.getY() - 24 - 4 - 30 - chestLine();
    }

    private boolean isOverPreview(double x, double y) {
        return x >= sideLeft() && x < sideLeft() + SIDE_WIDTH && y >= top + GAP && y < previewBottom();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }
        setFocused(null);
        if (isOverSwitch(event.x(), event.y())) {
            onlyCraftable = !onlyCraftable;
            scroll = 0.0;
            filter();
            return true;
        }
        int row = Mth.floor((event.y() - top - GAP) / rowHeight());
        if (event.x() >= left + GAP && event.x() < left + GAP + LIST_WIDTH && row >= 0 && row <= Category.values().length) {
            category = row == 0 ? null : Category.values()[row - 1];
            scroll = 0.0;
            filter();
            return true;
        }
        if (isOverPreview(event.x(), event.y())) {
            turning = true;
            return true;
        }
        if (event.x() >= gridRight() - 5 && event.x() < gridRight() && event.y() >= gridTop() && event.y() < gridBottom()) {
            scrolling = true;
            scrollTo(event.y());
            return true;
        }
        Catalog.Entry entry = at(event.x(), event.y());
        if (entry == null) {
            return false;
        }
        choose(entry);
        return true;
    }

    private void scrollTo(double y) {
        scroll = Mth.clamp((y - gridTop()) / (gridBottom() - gridTop()), 0.0, 1.0) * maxScroll();
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (turning) {
            angle += (float) dx * 2.0F;
            return true;
        }
        if (scrolling) {
            scrollTo(event.y());
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        turning = false;
        scrolling = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        scroll = Mth.clamp(scroll - dy * CELL, 0.0, maxScroll());
        return true;
    }

    /** The inventory key closes the workbench like any other, unless it is part of a word. */
    @Override
    public boolean keyPressed(KeyEvent event) {
        if (super.keyPressed(event)) {
            return true;
        }
        if (!search.isFocused() && minecraft.options.keyInventory.matches(event)) {
            onClose();
            return true;
        }
        return false;
    }
}
