# Ragdoll Butcher (`ragdollbutcher`) — Bản Thiết Kế Chi Tiết

## 1. Tổng quan & Định danh Mod
- **Tên mod:** Ragdoll Butcher
- **Mod ID:** `ragdollbutcher`
- **Phiên bản Minecraft & Loader:** Minecraft **1.21.1** — **NeoForge**
- **Package gốc:** `com.ragdollbutcher`
- **Giấy phép dự kiến:** MIT (phát triển độc lập, không sao chép hay sửa trực tiếp mã nguồn `Ragdollified`)
- **Quan hệ với Ragdollified:** Là addon mod độc lập phụ thuộc bắt buộc vào **Ragdollified (NeoForge 1.21.1)** thông qua Public API (`RagdollifiedApi`, `RagdollifiedServerApi`). Kiến trúc này tuân thủ hoàn toàn *Zarra Studios Restricted License v1.0* của Ragdollified, giúp dễ cập nhật khi Ragdollified ra phiên bản mới và có thể phát hành công khai trên Modrinth / CurseForge.

---

## 2. Ma trận Tương thích (Compatibility Matrix)

| Mod | Mức độ | Vai trò tích hợp |
|---|---|---|
| **Ragdollified** (`1.21.1 NeoForge`) | **Bắt buộc (`required`)** | Cung cấp physics ragdoll, cơ chế tự đóng băng khi nằm yên (`settled()`/`frozen()`), `setPersistent()`, `beginDrag()`, `raycast()` theo từng bộ phận. |
| **Farmer's Delight** | Tùy chọn (`optional`) | Dùng chung tag dao (`#c:tools/knives`, `#farmersdelight:tools/knives`), lọc `farmersdelight:ham`/thịt cắt vào `#butcher_only`, thưởng `Ham` cho Heo/Hoglin trên trạm mổ, và thêm công thức Cutting Board. |
| **Hands-On Delight** (`handson_delight`) | Tùy chọn (`optional`) | Đồng bộ triết lý tương tác trực tiếp ngoài thế giới (in-world carving, không GUI khi sơ chế) và không xung đột phím/chuột. |
| **AstikorCarts Redux** | Tùy chọn (`optional`) | Cho phép chất `CorpseEntity` (Supply/Animal Cart `4 điểm`, Hand Cart `2 điểm`, hỗ trợ cả `LARGE` & `COLOSSAL`) ở dạng tĩnh (0% CPU physics, tạm dừng phân hủy) và vận chuyển qua cổng End/Nether. |
| **Jade** | Tùy chọn (`optional`) | Hiển thị thông tin Xác, kích thước cụm Bàn mổ, Móc treo, và tải trọng Xác trên Xe kéo; tự gọn hóa HUD tĩnh mặc định để tránh chồng thông tin. |
| **KubeJS** (`1.21.1 NeoForge`) | Dự kiến mở rộng sau *(tạm hoãn)* | Có thể bổ sung script API (`RagdollButcherEvents`) khi cần mở rộng bằng JavaScript ngoài Datapack JSON. |

### Đảm bảo Không xung đột (Zero-Conflict Guarantees)
- **Fresh Player Animations / EMF / ETF:** Khi vác xác lên vai/lưng, mod **không** dùng Mixin ghi đè animation tay hay thân của người chơi. Xác được gắn render thông qua `RenderLayer` bám theo transform thân người chơi / passenger + hiệu ứng chậm di chuyển theo trọng lượng.
- **Mod mộ / xác người chơi (Corpse, Gravestone, Tombstone...):** Mặc định **bỏ qua cái chết của Player** (`enablePlayerCorpses = false`) để tránh mọi xung đột.

---

## 3. Kiến trúc Cốt lõi & Tối ưu Hiệu năng (`Hybrid`)

### 3.1. Mô hình Hybrid (`CorpseEntity` + `Ragdollified 1.1.1-RELEASE`)
Thay vì chỉ dựa vào dữ liệu in-memory tạm thời của ragdoll hoặc biến xác thành một item rơi vô hồn kiểu truyền thống, mod kết hợp:
1. **Server `CorpseEntity` nhẹ:** Là thực thể đại diện bền vững trên server, tự động lưu vào thế giới (save world) và đồng bộ multiplayer:
   - `mobType` (`ResourceLocation`), `mobDisplayName`, `entityDimensions` (`width`, `height`, `scale`, `isBaby`).
   - Dữ liệu ngoại hình mob (`appearanceTag` — màu lông cừu, yên, giáp, nghề nghiệp dân làng, thuộc tính biến thể...).
   - **Hai kho chứa tách biệt:**
     - `lootInventory`: Vật phẩm **không phải thịt** (giáp, vũ khí, yên, drop quái vật, vật phẩm không nằm trong tag `#ragdollbutcher:butcher_only`).
     - `butcherPool`: Danh sách thịt/da cần xẻ + tổng số bước xẻ (`maxSteps`) và số bước còn lại (`remainingSteps`).
   - Trạng thái vị trí / gắn kết (`CorpseState`): `GROUND`, `DRAGGING`, `CARRIED`, `TABLE`, `HOOK`, `CART`.
   - `despawnTimer` (đếm lùi thời gian tồn tại khi nằm ngoài đất).
   - `settledSnapshot` (vị trí/góc quay của các bộ phận đã chốt khi nằm yên để khôi phục qua chunk reload và tính toán bounding box/tư thế).
2. **Tối ưu ~0% CPU vật lý theo trạng thái (tương thích Ragdollified `1.1.1-RELEASE` trên 1.21.1 NeoForge):**
   - **Lúc vừa chết hoặc nằm ngoài đất (`GROUND`):** Tạo ragdoll với `SpawnOptions.builder().persistent(true)` để tồn tại bền vững. Trong bản `1.1.1-RELEASE`, `ClientRagdoll` tự động đóng băng physics body (`freezeBodies()` — kiểm tra qua `RagdollState.settled()` / `RagdollState.frozen()`) ngay khi xác ngừng chuyển động (~0% CPU physics) mà vẫn render và vẫn hỗ trợ `RagdollifiedApi.raycast(...)`. Khi người chơi quay lại chunk đã unload, `CorpseEntity` dựng lại ragdoll tại transform đã lưu để tự settle & freeze gọn gàng.
   - **Khi đang kéo lê (`DRAGGING`):** Dùng trực tiếp `RagdollifiedApi.beginDrag(...)` để bật lại mô phỏng vật lý và kéo xác theo con trỏ/vị trí người chơi.
   - **Khi đặt lên trạm hoặc mang vác (`TABLE`, `HOOK`, `CART`, `CARRIED`):** Gọi `RagdollifiedApi.remove(entityId)` để hủy hoàn toàn physics body (đạt **0 physics body / 0% CPU vật lý** thực sự) và render model mob ở tư thế cố định (nằm căn giữa mặt Bàn mổ, treo lủng lẳng trên Móc, nằm gọn trong thùng xe AstikorCarts, hoặc bám thân người chơi khi vác vai). Khi thả trở lại mặt đất (`GROUND`) hoặc kéo lê (`DRAGGING`), hệ thống spawn lại physics ragdoll từ vị trí thả.
   - *Mở rộng tương lai:* Khi `Ragdollified` phát hành bản `1.2.0+` cho NeoForge 1.21.1 bổ sung API `park()` / `unpark()` / `worldPose()`, `RagdollifiedBridge` có thể nâng cấp mượt mà để giữ nguyên `RagdollTransform[]` ngay cả khi nhấc xác lên trạm.

---

## 4. Điều kiện Tạo xác & Phạm vi Áp dụng
- **Chỉ áp dụng cho Mob:** Bỏ qua cái chết của `Player` theo mặc định (`enablePlayerCorpses = false`).
- **Chỉ kích hoạt khi do người chơi giết (`playerKillOnly = true`):**
  - Mob chết bởi máy farm tự động (rơi, lửa, dung nham, Entity Cramming, Iron Golem, mob đánh nhau...) vẫn rớt đồ vanilla bình thường — **không phá hỏng mob farm và tránh tràn xác**.
  - Có thể bật tắt trong config cho chế độ hardcore survival nếu người chơi muốn mọi cái chết đều để lại xác.
- **Mob to & Boss có rig trong Ragdollified:**
  - Các mob to và boss mà Ragdollified đã dựng sẵn rig (`Warden`, `Sniffer`, `Ravager`, `Iron Golem`, `Hoglin`, `Wither`, `Ender Dragon`...) **đều tạo xác bình thường**.
  - **An toàn sự kiện Boss:** Đảm bảo giữ nguyên 100% logic gốc của vanilla khi boss chết (mở cổng End, sinh Trứng Rồng, rớt XP, vụ nổ/nether star của Wither hoặc cấu hình phần thưởng), chỉ chặn phần item drop trùng lặp đưa vào xác.
- **Fallback an toàn về Vanilla Drop:**
  - Nếu một mob nằm trong `entityDenylist` của Ragdollified, nằm trong `#ragdollbutcher:corpse_denylist`, hoặc Ragdollified không thể khởi tạo ragdoll cho model đó (vd một số mob GeckoLib đặc thù chưa hỗ trợ), mod **không tạo `CorpseEntity`** mà để mob rớt đồ vanilla ngay lập tức — cam kết không bao giờ sinh ra xác tàng hình hay lỗi render.

---

## 5. Vòng lặp Gameplay: Loot vs Xẻ thịt 2 Tầng

### 5.1. Tự động phân tách Data-driven từ Loot Table gốc
- Khi mob bị người chơi hạ gục, mod đánh giá **loot table gốc** của mob (bao gồm cả hiệu ứng Looting trên vũ khí), sau đó tự động lọc qua Item Tag **`#ragdollbutcher:butcher_only`**:
  - Vật phẩm **KHÔNG** thuộc `#ragdollbutcher:butcher_only` (giáp đang mặc, vũ khí, yên, cung, tên, xương/bột xương từ quái, ngọc Ender...) → đưa vào `lootInventory`.
  - Vật phẩm **THUỘC** `#ragdollbutcher:butcher_only` (thịt sống, da sống, lông cừu/lông thỏ, v.v.) → đưa vào `butcherPool`.
- Nhờ dùng trực tiếp loot table gốc + tag, mod **tự động tương thích với hầu hết mob từ các mod khác** mà không cần viết cấu hình thủ công cho từng con.

### 5.2. Loot đồ (Không phải thịt)
- **Chuột phải bằng tay không / vật phẩm không phải dao** lên xác:
  - Mở **Loot UI gọn** hiển thị các vật phẩm trong `lootInventory` (kèm nút **Loot All / Lấy nhanh**).
  - Tuyệt đối **không thể lấy thịt** qua Loot UI; muốn lấy thịt từ động vật bắt buộc phải xẻ thịt bằng dao.

### 5.3. Xẻ thịt trực tiếp ngoài thế giới (2 Tầng)
- **Chuột phải / giữ bằng công cụ thuộc `#ragdollbutcher:butcher_knives`** (bao gồm dao của mod, `#c:tools/knives`, `#farmersdelight:tools/knives`):
  - Tiến hành xẻ thịt từng bước trực tiếp trên xác ngoài thế giới (có particle máu tùy biến màu, âm thanh cắt/xẻ, tiến độ theo từng nhát chặt, tiêu hao độ bền dao).
  - Ở **nhát xẻ cuối cùng**, xác biến mất ngay lập tức kèm hiệu ứng hoàn tất (nếu trong `lootInventory` vẫn còn đồ chưa lấy, sẽ tự rớt ra đất để tránh mất đồ).
- **Tầng 1 — Xẻ tại chỗ ngoài đất (Field Dressing):**
  - Nhận sản lượng thịt/da tiêu chuẩn từ `butcherPool` (100% lượng drop gốc).
- **Tầng 2 — Xẻ trên Bàn mổ hoặc Móc treo (Station Butchering):**
  - Không bắt buộc chờ thời gian ráo máu — **xẻ được ngay lập tức** sau khi đặt lên Bàn mổ hoặc treo lên Móc.
  - Nhận **sản lượng thưởng x2** (`stationBonusMultiplier = 2.0`, làm tròn lên từng nhát cắt, kèm **sàn thưởng tối thiểu cố định `+2` thịt & `+1` da/phụ phẩm chính** cho cả xác) cộng thêm **phụ phẩm thưởng** (`tallow`, `bone`), đảm bảo xẻ trên trạm luôn vượt trội xẻ dưới đất bất kể RNG vanilla.
  - **Hiển thị Hybrid cho xác trên Bàn mổ & Móc treo:** Các động vật vanilla (`Cow`, `Mooshroom`, `Pig`, `Sheep`, `Goat`, `Hoglin`, `Chicken`, `Rabbit`) dùng **Custom Carcass Model** treo ngược 2 chân sau kiểu lò mổ (Móc treo) hoặc nằm ngửa trên mặt bàn, tự động chuyển đổi ngoại hình qua **3 giai đoạn xẻ** (*Nguyên vẹn → Lột da/Mở sườn → Khung xương*). Mọi mob từ mod khác dùng thuật toán **auto-pose sửa trục treo** chúc đầu xuống dưới móc không bao giờ xuyên trần, giữ 100% tương thích Datapack/KubeJS.
- **Xử lý Mob to / Boss không có thịt riêng trong Vanilla (`Warden`, `Sniffer`, `Ender Dragon`...):**
  - Giữ nguyên loot gốc của mob, khi xẻ trên Bàn mổ to sẽ thưởng thêm một số tài nguyên vanilla hợp lý (xương, da, sculk/vật phẩm phù hợp — bật/tắt được trong config `enableBossVanillaBonuses`).
  - Cung cấp sẵn **mẫu Datapack và KubeJS** để người chơi/modpack dev tự định nghĩa thịt rồng, vảy rồng, mô Warden, v.v. mà không làm phình danh sách item mặc định của mod.

### 5.4. Item & Block mới tối giản
- **Blocks:**
  1. `Modular Butcher Table` (`ragdollbutcher:butcher_table`): Bàn mổ ghép nối linh hoạt.
  2. `Meat Hook` (`ragdollbutcher:meat_hook`): Móc treo thịt.
- **Items:**
  1. `Butcher Knife` (`ragdollbutcher:butcher_knife`): Dao mổ cơ bản của mod (ưu tiên tương thích song song với dao Farmer's Delight qua tag).
  2. `Tow Rope` (`ragdollbutcher:tow_rope`): Dây kéo chuyên dụng hỗ trợ kéo/chất xác nặng (`LARGE`, `COLOSSAL`) lên xe kéo hoặc bàn mổ lớn.
  3. Phụ phẩm thưởng tối giản: `Tallow` (`ragdollbutcher:tallow` — dùng làm đuốc/nến/nhiên liệu hoặc chế tạo trong modpack).

---

## 6. Phân hạng Kích cỡ (`SizeTier`) & Bàn mổ Ghép nối Linh hoạt

Chỉ có **1 loại block Bàn mổ (`Modular Butcher Table`)**. Khi đặt nhiều block Bàn mổ cạnh nhau theo mặt phẳng ngang, chúng tự nối thành một mặt bàn liền mạch. Khi đặt xác lên bàn, hệ thống tìm cụm bàn liên thông chứa vị trí đó và kiểm tra kích thước hình chữ nhật trống tối thiểu tương ứng với `SizeTier` của mob:

| Hạng kích cỡ (`SizeTier`) | Ví dụ Mob | Treo Móc (`Meat Hook`) | Bàn mổ tối thiểu | Vác vai (`Carry`) | Kéo lê / Xe `AstikorCarts` |
|---|---|---:|---:|---|---|
| **SMALL** | Gà, Thỏ, Cáo, Mèo, Vẹt, Ếch... | Có | **1×1** | Có (không chậm) | Kéo nhanh / Xếp nhiều xác lên xe |
| **MEDIUM** | Bò, Heo, Cừu, Dê, Ngựa, Lạc đà, Zombie, Skeleton... | Có | **2×1** (hoặc 2×2) | Có (chậm vừa) | Kéo vừa / Chở dễ trên xe kéo |
| **LARGE** | **Warden, Sniffer, Ravager, Iron Golem, Hoglin, Polar Bear...** | **Không** | **3×3** | **Không** | Kéo chậm / Dây kéo / Chở lên xe `AstikorCarts` |
| **COLOSSAL** | **Ender Dragon**, Wither cỡ lớn, rồng/boss khổng lồ từ mod khác | **Không** | **5×5+** | **Không** | Kéo rất chậm / Dây kéo / Chất lên xe kéo (hỗ trợ qua cổng End/Nether) |

- **Móc treo (`Meat Hook`):** Chỉ nhận `SMALL` và `MEDIUM`, render ragdoll treo lủng lẳng theo chân/thân, tạm dừng timer phân hủy, phù hợp bảo quản xác và trang trí.
- **Tự động phân hạng cho mob mod khác:** Nếu mob không có `ButcherProfile` riêng trong Datapack/KubeJS, `SizeTier.fromDimensions(width, height)` sẽ tự suy ra hạng dựa theo kích thước hitbox của mob.

---

## 7. Di chuyển Xác & Hệ thống Điều khiển

### 7.1. Thao tác mặc định (Thuần chuột — 0 xung đột Keybind)
| Thao tác | Hành động |
|---|---|
| **Chuột phải** (không cầm dao) | Mở Loot UI gọn (đồ không phải thịt) |
| **Chuột phải / Giữ** (cầm dao thuộc `#ragdollbutcher:butcher_knives`) | Xẻ thịt từng bước trực tiếp ngoài thế giới |
| **Shift + Chuột phải ngắn** | **Kéo lê xác** bằng vật lý thật (`beginDrag`), tốc độ di chuyển giảm theo `weight` của xác |
| **Shift + Giữ chuột phải (~0.6s)** | **Vác xác lên vai/lưng** (chỉ `SMALL`/`MEDIUM`; render bám thân, không đụng animation người chơi) |
| **Chuột phải** vào Bàn mổ / Móc treo / Xe Astikor (khi đang kéo, vác hoặc buộc Dây kéo) | Đặt **chính xác cái xác đang cầm/kéo** lên Bàn mổ (kiểm tra đủ diện tích `SizeTier`), treo lên Móc, hoặc chất lên Xe kéo |

### 7.2. Tùy biến phím trong Cài đặt
- Đăng ký sẵn **2 KeyMapping tùy chọn** trong **Minecraft Controls** (mặc định `UNBOUND`):
  1. `Drag Corpse` (`key.ragdollbutcher.drag_corpse`)
  2. `Carry Corpse` (`key.ragdollbutcher.carry_corpse`)
- Trong **Client Config**:
  - `allowShiftRightClickMove` (mặc định `true`): Người chơi có thể tắt thao tác `Shift + Chuột phải` nếu đã gán phím riêng trong Controls để tránh nhầm khi đang sneak.
  - `carryHoldTicks` (mặc định `12` ticks = `0.6s`): Thời gian nhấn giữ chuột để nhấc xác lên vai.

### 7.3. Vận chuyển xác lớn & Qua cổng dịch chuyển
- Người chơi có thể kéo lê hoặc chất cả xác `LARGE` / `COLOSSAL` (như **Warden** hoặc **Ender Dragon**) lên xe kéo **AstikorCarts Redux** để mang chiến lợi phẩm về phòng mổ ở căn cứ chính.
- Hỗ trợ chuyển `CorpseEntity` an toàn qua cổng End / Nether (`allowPortalTransport = true`, kèm dữ liệu ngoại hình và ragdoll pose được khôi phục lại khi qua chiều không gian mới).

---

## 8. Hệ thống Mở rộng Datapack & KubeJS

### 8.1. Datapack (`data/<namespace>/ragdollbutcher/butcher_profiles/<id>.json`)
Hỗ trợ tải lại nóng bằng lệnh `/reload`. Các trường JSON:
- `entity` (optional `ResourceLocation`): ID mob cụ thể (vd `"minecraft:warden"`).
- `entity_tag` (optional `TagKey<EntityType<?>>`): Áp dụng cho cả nhóm mob (vd `"#c:animals"`).
- `size_tier` (`"small" | "medium" | "large" | "colossal"`): Hạng kích cỡ.
- `min_table_width`, `min_table_length` (int): Kích thước Bàn mổ tối thiểu (vd `3`, `3` cho Warden; `5`, `5` cho Ender Dragon).
- `can_hang`, `can_carry`, `can_drag`, `can_cart` (boolean): Quyền tương tác di chuyển & trạm.
- `weight` (float `0.0–1.0`): Trọng lượng làm chậm khi kéo/vác.
- `steps` (int): Số nhát/bước xẻ thịt.
- `tool_tag` (`ResourceLocation`): Tag dụng cụ yêu cầu (mặc định `ragdollbutcher:butcher_knives`).
- `auto_split_mob_loot` (boolean): Có tự tách thịt từ loot table gốc của mob hay không.
- `field_loot_table` (optional `ResourceLocation`): Loot table bổ sung/thay thế khi xẻ ngoài đất.
- `station_bonus_loot_table` (optional `ResourceLocation`): Loot table thưởng khi xẻ trên Bàn mổ / Móc treo.
- `station_bonus_multiplier` (float): Hệ số nhân sản lượng trên trạm (mặc định `2.0`).
- `blood_color` (hex string / int, vd `"#9E1B1B"`): Màu particle máu khi xẻ (hỗ trợ mob đặc biệt như máu xanh/tím/đen).

### 8.2. KubeJS Plugin (`1.21.1 NeoForge`, soft-compat)
- Kích hoạt khi có mod KubeJS:
  - `RagdollButcherEvents.profiles(event => { ... })`: Thêm, sửa, ghi đè hoặc vô hiệu hóa profile cho mob từ mod khác bằng JavaScript.
  - Runtime hooks: `onCorpseSpawn`, `onButcherStep`, `onButcherComplete` để gắn điều kiện quest, kỹ năng hoặc drop tùy biến.

---

## 9. Vòng đời Xác & Bảo vệ Hiệu năng
- **Timer cố định ngoài đất:** Mặc định **6000 ticks (5 phút)**, cấu hình được trong Common Config (`corpseLifetimeTicks`).
- **Tạm dừng phân hủy trên trạm:** Khi xác được đặt trên **Bàn mổ (`TABLE`)** hoặc treo trên **Móc treo (`HOOK`)**, timer phân hủy tạm dừng hoàn toàn để lưu giữ lâu dài.
- **Biến mất khi xẻ xong:** Xác biến mất ngay ở nhát xẻ cuối cùng kèm particle và âm thanh.
- **Giới hạn an toàn theo vùng:** `maxCorpsesPerArea` (mặc định `24` xác trong bán kính `areaCapRadius = 32` blocks). Khi vượt ngưỡng, xác cũ nhất (ưu tiên xác đã loot hết) sẽ được dọn để bảo vệ TPS/FPS.
