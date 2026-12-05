# GtmFissionReactor

[中文](#中文) | [English](#english)

---

## 中文

GtmFissionReactor 是 Minecraft 1.21.1 的 GregTech CEu Modern 附属模组，为格雷科技加入了一套以摆放方式为核心的核裂变反应堆玩法。

不同的核素、不同的摆放方式，构成不同的、独属于你的反应堆。你需要自己决定它是什么堆：增殖堆、动力堆，还是一座维护成本极低的持久堆。

### 玩法特色

- **燃料由摆放决定**：每个燃料块只与相邻的燃料块相互作用。热量来自燃料块之间的接触面，你如何排列燃料，决定了堆芯的温度和输出。
- **多种核素，各有定位**：铀 235、铀 238、钚 239、钚 241、钍 232、铀 233，每种都有单块和三联块两种规格。
- **燃料会损耗**：燃料块依次经历 4 个衰减阶段，每个阶段产热逐步下降。但即便完全耗尽，燃料块仍会产热，并且不再被消耗。
- **耗尽的燃料不是废物**：把完全衰减的燃料块粉碎、离心，可以得到新的核素和稀有元素。
- **会爆炸**：堆芯温度超过线圈上限时，每超过 1 K 都会提高爆炸概率。

### 反应堆

反应堆是一座 7×7×7 的多方块结构，由裂变堆外壳、裂变堆智能外壳、控制器、线圈和燃料块组成。外壳上可以安装 1 个能源输出仓和至多 1 个流体输入仓。

输出功率与堆芯温度的三次方成正比：5000 K 约 25,000 EU/t。实际输出还受能源输出仓的限制。

线圈决定温度上限，每 5 秒结算一次热量、燃料损耗和冷却。

#### 核素

| 燃料块 | 每个接触面产热 | 对相邻燃料的损耗 | 耐久上限 | 衰减后粉碎可得 |
| --- | --- | --- | --- | --- |
| 铀 235 | 2 K | 1 | 5,000 | 裂变碎片 |
| 铀 238 | 0.2 K | 0.1 | 3,000 | 钚 239、钚 241 |
| 钚 239 | 2.5 K | 1.5 | 4,000 | 裂变碎片 |
| 钚 241 | 3 K | 1 | 8,000 | 裂变碎片 |
| 钍 232 | 0.1 K | 0 | 2,000 | 铀 233、钍 |
| 铀 233 | 4 K | 1 | 10,000 | 裂变碎片 |

三联块的数值约为单块的 3 倍。以上数值都写在数据包里，可以用资源包或数据包覆盖。

#### 几种思路

- **增殖堆**：用钍 232 和铀 238 做燃料。它们产热很少，但完全衰减后能粉碎出铀 233 和钚，为下一座反应堆准备燃料。
- **动力堆**：用铀 233 最大化单位接触面的产热。
- **持久堆**：利用完全衰减的燃料仍然产热、却不再消耗的特性，做一座不需要维护的堆。
- **后期**：兼顾以上几点，单堆输出可以超过 1,000,000 EU/t。

#### 乏燃料处理

- 粉碎完全衰减的铀 235、钚或铀 233 燃料块，得到重核碎片和轻核碎片，离心后可以得到碘、氙、钇、稀土泥、钌、钼、钡等产物。
- 粉碎完全衰减的钍 232 燃料块，得到铀 233 和钍。
- 粉碎完全衰减的铀 238 燃料块，得到钚 239 和钚 241。

#### 冷却

冷却液从流体输入仓抽取，每 5 秒消耗一次：

| 冷却液 | 每次用量 | 每次降温 |
| --- | --- | --- |
| 液氦 | 6,000 mB | 400 K |
| 末地空气 | 8,000 mB | 350 K |
| 下界空气 | 12,000 mB | 300 K |
| 液态空气 | 16,000 mB | 200 K |

反应堆会优先使用降温效果最强的可用冷却液。

#### 其他机制

- **燃料块交换器**：一种手持电动工具。主手持有、副手拿一个未完全衰减的燃料块，对准完全衰减的燃料块右键，即可在不停堆的情况下完成替换。32 格内的完全衰减燃料块会透过外壳高亮显示。每次替换消耗 100,000 EU。
- **中子素吸收块**：算作燃料块，但不产热、不会被消耗。每个与燃料块接触的面，使温度上限提高线圈温度的 2.5%。
- **红石输出**：在控制器界面设定温度阈值，堆芯温度超过阈值时，每块已成形的智能外壳都会输出强度 15 的红石信号。
- **耐久附魔**：燃料块可以附魔耐久，等级越高，损耗越慢，并且会随衰减一路继承下去。

### 运行环境

- Minecraft 1.21.1
- NeoForge 21.1.x
- GregTech CEu Modern
- 可选支持：JEI、Jade

### 从源码构建

```bash
gradlew build
```

构建产物在 `build/libs/`。

编译依赖的第三方 jar 放在项目的 `libs/` 目录下，出于版权原因不在仓库中。你需要自行准备：GregTech CEu、JEI、Jade，以及 GTCEu 内嵌的 Registrate、ModularUI、Configuration。具体文件名见 `build.gradle`。

---

## English

GtmFissionReactor is an addon for GregTech CEu Modern on Minecraft 1.21.1. It adds a fission reactor whose behaviour is decided by how you lay it out.

Different nuclides in different arrangements make different reactors, each one yours. You decide what it is: a breeder, a power reactor, or a maintenance-free long-runner.

### Features

- **Layout is the design**: every fuel block interacts only with the fuel blocks it touches. Heat comes from the contact faces between fuel, so the arrangement sets the core temperature and the output.
- **Six nuclides, six roles**: uranium 235, uranium 238, plutonium 239, plutonium 241, thorium 232 and uranium 233, each as a single or a triple fuel block.
- **Fuel wears out**: a fuel block goes through four decay stages and gives less heat in each. Even a fully spent block still gives heat, and is never consumed.
- **Spent fuel is not waste**: macerate and centrifuge fully decayed fuel to recover nuclides and rare elements.
- **It explodes**: above the coil limit, every Kelvin over it adds to the chance of an explosion.

### The reactor

The reactor is a 7×7×7 multiblock made of fission reactor casings, smart casings, a controller, coils and fuel blocks. The shell takes 1 energy output hatch and at most 1 fluid input hatch.

Output scales with the cube of the core temperature: about 25,000 EU/t at 5,000 K, capped by what the energy output hatch can pass.

The coils set the temperature limit. Heat, fuel wear and cooling are settled every 5 seconds.

#### Nuclides

| Fuel block | Heat per contact face | Wear on neighbours | Durability cap | Macerating a fully decayed block gives |
| --- | --- | --- | --- | --- |
| Uranium 235 | 2 K | 1 | 5,000 | Fission fragments |
| Uranium 238 | 0.2 K | 0.1 | 3,000 | Plutonium 239, plutonium 241 |
| Plutonium 239 | 2.5 K | 1.5 | 4,000 | Fission fragments |
| Plutonium 241 | 3 K | 1 | 8,000 | Fission fragments |
| Thorium 232 | 0.1 K | 0 | 2,000 | Uranium 233, thorium |
| Uranium 233 | 4 K | 1 | 10,000 | Fission fragments |

Triple blocks are roughly three times the single ones. All of these values live in data packs, so a pack can override them.

#### Ways to run it

- **Breeder**: run thorium 232 and uranium 238. They give little heat, but their spent blocks macerate into uranium 233 and plutonium to fuel your next reactor.
- **Power reactor**: use uranium 233 for the most heat per contact face.
- **Long-runner**: fully decayed fuel still heats and is never consumed, so a reactor built around it needs no attention.
- **Endgame**: combine all of the above, and a single reactor can pass 1,000,000 EU/t.

#### Reprocessing

- Macerate fully decayed uranium 235, plutonium or uranium 233 fuel into heavy and light core fragments; centrifuging them yields iodine, xenon, yttrium, rare earth sludge, ruthenium, molybdenum, barium and more.
- Macerate fully decayed thorium 232 fuel into uranium 233 and thorium.
- Macerate fully decayed uranium 238 fuel into plutonium 239 and plutonium 241.

#### Coolant

Coolant is drawn from the fluid input hatch, once every 5 seconds:

| Coolant | Per cycle | Cooling per cycle |
| --- | --- | --- |
| Liquid helium | 6,000 mB | 400 K |
| Ender air | 8,000 mB | 350 K |
| Nether air | 12,000 mB | 300 K |
| Liquid air | 16,000 mB | 200 K |

The reactor uses the strongest coolant it can supply.

#### More mechanics

- **Fuel block exchanger**: a hand-held electric tool. Hold it in the main hand and a fuel block that is not fully decayed in the off hand, then right click a fully decayed fuel block to swap them without taking the reactor apart. Fully decayed blocks within 32 blocks are highlighted through the casing. A swap costs 100,000 EU.
- **Neutronium absorber**: counts as a fuel block, but gives no heat and is never consumed. Each of its faces touching a fuel block raises the temperature limit by 2.5% of the coil temperature.
- **Redstone output**: set a temperature threshold in the controller GUI. Above it, every formed smart casing emits a strength 15 redstone signal.
- **Unbreaking**: fuel blocks can be enchanted with Unbreaking. Higher levels slow the wear, and the enchantment carries through every decay stage.

### Requirements

- Minecraft 1.21.1
- NeoForge 21.1.x
- GregTech CEu Modern
- Optional: JEI, Jade

### Building from source

```bash
gradlew build
```

The jar ends up in `build/libs/`.

The third-party jars the build compiles against live in the project's `libs/` folder and are not in this repository for licensing reasons. Provide them yourself: GregTech CEu, JEI, Jade, and GTCEu's embedded Registrate, ModularUI and Configuration. See `build.gradle` for the exact file names.
