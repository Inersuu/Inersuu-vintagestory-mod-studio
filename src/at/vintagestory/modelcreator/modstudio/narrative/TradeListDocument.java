package at.vintagestory.modelcreator.modstudio.narrative;

import at.vintagestory.modelcreator.modstudio.json.VsJson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Lossless Vintage Story 1.22 Trade List document wrapper ({@code assets/<modid>/config/tradelists/*.json}).
 * Mutates existing {@link JsonObject} nodes in place so unknown keys at root, side, stock/price,
 * or individual trade item level are preserved during round-trip edits.
 */
public class TradeListDocument {

    public enum Side {
        SELLING("selling"),
        BUYING("buying");

        private final String jsonKey;

        Side(String jsonKey) {
            this.jsonKey = jsonKey;
        }

        public String jsonKey() {
            return jsonKey;
        }
    }

    public record TradeItem(
            String code,
            String type,
            int stacksize,
            double stockAvg,
            double stockVar,
            double priceAvg,
            double priceVar,
            String attributesJson
    ) {
        public TradeItem {
            code = code == null ? "" : code.trim();
            type = (type == null || type.isBlank()) ? "item" : type.trim();
            stacksize = Math.max(1, stacksize);
            stockAvg = Math.max(0.0, stockAvg);
            stockVar = Math.max(0.0, stockVar);
            priceAvg = Math.max(0.0, priceAvg);
            priceVar = Math.max(0.0, priceVar);
            attributesJson = attributesJson == null ? "" : attributesJson.trim();
        }
    }

    private JsonObject root;
    private Path filePath;

    public TradeListDocument() {
        this(new JsonObject(), null);
    }

    public TradeListDocument(JsonObject root, Path filePath) {
        this.root = root != null ? root : new JsonObject();
        this.filePath = filePath;
    }

    public static TradeListDocument load(Path path) throws IOException {
        return new TradeListDocument(VsJson.readObject(path), path);
    }

    public static TradeListDocument createTraderPreset() {
        TradeListDocument doc = new TradeListDocument();
        doc.setMoneyAvg(25.0);
        doc.setMoneyVar(5.0);

        doc.setMaxItems(Side.SELLING, 12);
        doc.addItem(Side.SELLING, new TradeItem("game:gear-temporal", "item", 1, 1.0, 0.5, 18.0, 4.0, ""));
        doc.addItem(Side.SELLING, new TradeItem("game:bread-spelt-perfect", "item", 8, 4.0, 1.0, 2.0, 0.5, ""));
        doc.addItem(Side.SELLING, new TradeItem("game:beeswax", "item", 2, 4.0, 1.0, 2.0, 0.5, ""));

        doc.setMaxItems(Side.BUYING, 12);
        doc.addItem(Side.BUYING, new TradeItem("game:honeycomb", "item", 4, 8.0, 2.0, 2.0, 0.5, ""));
        doc.addItem(Side.BUYING, new TradeItem("game:hide-pelt-medium", "item", 2, 6.0, 2.0, 4.0, 1.0, ""));
        doc.addItem(Side.BUYING, new TradeItem("game:ore-quartz", "item", 8, 6.0, 2.0, 3.0, 1.0, ""));
        return doc;
    }

    public static TradeListDocument createVillagerPreset() {
        TradeListDocument doc = new TradeListDocument();
        doc.setMoneyAvg(15.0);
        doc.setMoneyVar(4.0);

        doc.setMaxItems(Side.SELLING, 8);
        doc.addItem(Side.SELLING, new TradeItem(
                "game:lore-scroll", "item", 1, 2.0, 1.0, 6.0, 2.0,
                "{\"category\": \"villager\"}"
        ));
        doc.addItem(Side.SELLING, new TradeItem("game:lootvessel-seed", "block", 1, 2.0, 1.0, 5.0, 1.0, ""));
        doc.addItem(Side.SELLING, new TradeItem("game:vegetable-parsnip", "item", 8, 6.0, 2.0, 2.0, 0.5, ""));

        doc.setMaxItems(Side.BUYING, 8);
        doc.addItem(Side.BUYING, new TradeItem("game:firewood", "item", 16, 10.0, 3.0, 1.0, 0.25, ""));
        doc.addItem(Side.BUYING, new TradeItem("game:clay-blue", "item", 16, 8.0, 2.0, 2.0, 0.5, ""));
        return doc;
    }

    public void save(Path target) throws IOException {
        VsJson.write(target, root);
        this.filePath = target;
    }

    public JsonObject getRoot() {
        return root;
    }

    public void replaceRoot(JsonObject newRoot) {
        this.root = newRoot != null ? newRoot : new JsonObject();
    }

    public void replaceFromJson(String jsonText) {
        this.root = VsJson.parseObject(jsonText);
    }

    public Path getFilePath() {
        return filePath;
    }

    public void setFilePath(Path filePath) {
        this.filePath = filePath;
    }

    public String toPrettyJson() {
        return VsJson.formatPretty(root);
    }

    // ===== Money =====

    public double getMoneyAvg() {
        JsonObject money = VsJson.getObject(root, "money");
        return VsJson.getDouble(money, "avg", 20.0);
    }

    public void setMoneyAvg(double avg) {
        JsonObject money = VsJson.getOrCreateObject(root, "money");
        money.addProperty("avg", VsJson.round3(Math.max(0.0, avg)));
    }

    public double getMoneyVar() {
        JsonObject money = VsJson.getObject(root, "money");
        return VsJson.getDouble(money, "var", 4.0);
    }

    public void setMoneyVar(double var) {
        JsonObject money = VsJson.getOrCreateObject(root, "money");
        money.addProperty("var", VsJson.round3(Math.max(0.0, var)));
    }

    // ===== Selling / Buying Sections =====

    public int getMaxItems(Side side) {
        if (side == null) return 10;
        JsonObject sideObj = VsJson.getObject(root, side.jsonKey());
        return VsJson.getInt(sideObj, "maxItems", 10);
    }

    public void setMaxItems(Side side, int maxItems) {
        if (side == null) return;
        JsonObject sideObj = VsJson.getOrCreateObject(root, side.jsonKey());
        sideObj.addProperty("maxItems", Math.max(0, maxItems));
    }

    public List<TradeItem> getItems(Side side) {
        List<TradeItem> out = new ArrayList<>();
        if (side == null) return out;
        JsonArray list = getListArray(side, false);
        if (list == null) return out;

        for (JsonElement el : list) {
            if (!el.isJsonObject()) continue;
            JsonObject obj = el.getAsJsonObject();
            String code = VsJson.getString(obj, "code", "");
            String type = VsJson.getString(obj, "type", "item");
            int stacksize = VsJson.getInt(obj, "stacksize", 1);
            JsonObject stock = VsJson.getObject(obj, "stock");
            double stockAvg = VsJson.getDouble(stock, "avg", 1.0);
            double stockVar = VsJson.getDouble(stock, "var", 0.0);
            JsonObject price = VsJson.getObject(obj, "price");
            double priceAvg = VsJson.getDouble(price, "avg", 1.0);
            double priceVar = VsJson.getDouble(price, "var", 0.0);
            String attributesJson = "";
            if (obj.has("attributes") && !obj.get("attributes").isJsonNull()) {
                attributesJson = VsJson.formatPretty(obj.get("attributes"));
            }
            out.add(new TradeItem(code, type, stacksize, stockAvg, stockVar, priceAvg, priceVar, attributesJson));
        }
        return out;
    }

    public void addItem(Side side, TradeItem item) {
        if (side == null || item == null) return;
        JsonArray list = getListArray(side, true);
        JsonObject obj = new JsonObject();
        applyTradeItem(obj, item);
        list.add(obj);
    }

    /**
     * Updates an existing item in place so unknown properties on that JSON object
     * (and inside its {@code stock} / {@code price} objects) are preserved losslessly.
     */
    public void updateItem(Side side, int index, TradeItem item) {
        if (side == null || item == null) return;
        JsonArray list = getListArray(side, false);
        if (list == null || index < 0 || index >= list.size()) {
            return;
        }
        JsonElement el = list.get(index);
        JsonObject obj;
        if (el.isJsonObject()) {
            obj = el.getAsJsonObject();
        } else {
            obj = new JsonObject();
            list.set(index, obj);
        }
        applyTradeItem(obj, item);
    }

    public void removeItem(Side side, int index) {
        if (side == null) return;
        JsonArray list = getListArray(side, false);
        if (list == null || index < 0 || index >= list.size()) {
            return;
        }
        list.remove(index);
    }

    public void moveItem(Side side, int fromIndex, int toIndex) {
        if (side == null) return;
        JsonArray list = getListArray(side, false);
        if (list == null || fromIndex < 0 || fromIndex >= list.size()
                || toIndex < 0 || toIndex >= list.size() || fromIndex == toIndex) {
            return;
        }
        List<JsonElement> elements = new ArrayList<>(list.size());
        for (JsonElement el : list) {
            elements.add(el);
        }
        JsonElement moved = elements.remove(fromIndex);
        elements.add(toIndex, moved);
        JsonArray reordered = new JsonArray();
        for (JsonElement el : elements) {
            reordered.add(el);
        }
        JsonObject sideObj = VsJson.getOrCreateObject(root, side.jsonKey());
        sideObj.add("list", reordered);
    }

    private JsonArray getListArray(Side side, boolean createIfMissing) {
        JsonObject sideObj = createIfMissing
                ? VsJson.getOrCreateObject(root, side.jsonKey())
                : VsJson.getObject(root, side.jsonKey());
        if (sideObj == null) {
            return null;
        }
        JsonArray list = VsJson.getArray(sideObj, "list");
        if (list == null && createIfMissing) {
            if (!sideObj.has("maxItems")) {
                sideObj.addProperty("maxItems", 10);
            }
            list = new JsonArray();
            sideObj.add("list", list);
        }
        return list;
    }

    private static void applyTradeItem(JsonObject target, TradeItem item) {
        target.addProperty("code", item.code());
        target.addProperty("type", item.type());
        target.addProperty("stacksize", Math.max(1, item.stacksize()));

        JsonObject stock = VsJson.getOrCreateObject(target, "stock");
        stock.addProperty("avg", VsJson.round3(item.stockAvg()));
        stock.addProperty("var", VsJson.round3(item.stockVar()));

        JsonObject price = VsJson.getOrCreateObject(target, "price");
        price.addProperty("avg", VsJson.round3(item.priceAvg()));
        price.addProperty("var", VsJson.round3(item.priceVar()));

        if (item.attributesJson() == null || item.attributesJson().isBlank()) {
            target.remove("attributes");
        } else {
            JsonObject parsedAttrs = VsJson.parseObject(item.attributesJson());
            target.add("attributes", parsedAttrs);
        }
    }
}
