# Penjadwalan Task Cloud dengan Algoritma Hybrid: H-PSO vs PSO-HC

Tugas SOKA Semester 5 (minggu 13–14), Kelompok 3.
Simulator: **CloudSim Plus 8.5** (Java 17, Maven).

| Nama | NRP |
|---|---|
| Zein Muhammad Hasan | 5027241035 |
| Ahmad Rafi Fadhillah Dwiputra | 5027241068 |
| Naruna Vicranthyo Putra Gangga | 5027241105 |
| Paundra Pujo Darmawan | 5027241008 |
| Hansen Chang | 5027241028 |

> **Ringkasan hasil.** Kami mengimplementasikan dua algoritma **hybrid heuristik + metaheuristik** dari paper ilmiah, yaitu
> **H-PSO** (heuristic-seeded PSO, Barut & Fırıldak 2025) dan **PSO-HC** (PSO + Hill Climbing, Dordaie & Navimipour 2018).
> Keduanya diuji pada 32 workload yang sama dengan tugas sebelumnya (wave 1–3, **272 run**), dengan inti PSO dan anggaran
> **3.000 evaluasi fitness** yang identik.
> **H-PSO adalah hybrid yang unggul**: makespan lebih kecil di 20/32 instance (Wilcoxon `p = 0,0042`) dan energi lebih hemat
> di 27/32 instance (`p = 0,0003`).
> Pada **N ≤ 1.000 keduanya setara** (selisih rata-rata ±1%, `p = 0,82`). Pada **N ≥ 2.000, H-PSO menang di 12/12 instance**
> dengan makespan **18–51% lebih kecil**. Kelemahannya, **PSO-HC lebih baik dalam success rate** (deadline terpenuhi) di 31/32 instance.

**Presentasi interaktif 3D:** buka [`presentation/index.html`](presentation/index.html) di browser (lihat [bagian 9](#9-explainer-3d-interaktif)).

Daftar isi:
[1 Masalah](#1-masalah-yang-diselesaikan) · [2 Sistem](#2-sistem-yang-disimulasikan) · [3 Algoritma](#3-algoritma-hybrid-dengan-bahasa-sederhana) · [4 Rancangan Eksperimen](#4-rancangan-eksperimen) · [5 Hasil](#5-hasil-eksperimen) · [6 Kesimpulan](#6-kesimpulan) · [7 Tanya-Jawab](#7-pertanyaan-yang-mungkin-muncul) · [8 Batasan](#8-batasan-yang-harus-disebut-saat-presentasi) · [9 Explainer 3D](#9-explainer-3d-interaktif) · [10 Menjalankan](#10-cara-menjalankan)

---

## 1. Masalah yang Diselesaikan

Terdapat **N task** independen yang harus dijalankan di **20 VM** heterogen. Algoritma penjadwal menentukan **task mana dijalankan di VM mana** dengan tujuan:

1. **Makespan** sekecil mungkin (task terakhir selesai secepat mungkin).
2. **Energi** sekecil mungkin.

Ruang solusinya berukuran $20^N$, sehingga untuk N = 100 saja sudah mustahil dicoba satu per satu.
**Metaheuristik murni** (seperti PSO) mencari tanpa pengetahuan masalah dan mulai dari titik acak. Pada tugas sebelumnya, metaheuristik murni
tertinggal dari heuristik klasik saat N ≥ 500. **Algoritma hybrid** menggabungkan heuristik (pengetahuan spesifik masalah) dengan
metaheuristik (pencarian global) untuk menutup celah itu.

### Istilah Kunci
| Istilah | Arti |
| --- | --- |
| **Makespan** | Waktu dari simulasi mulai hingga task terakhir selesai (detik). Makin kecil makin baik. |
| **FE** (*Fitness Evaluation*) | Jumlah kandidat jadwal yang dinilai. Kedua hybrid mendapat anggaran yang sama, yaitu 3.000 FE. |
| **gBest / pBest** | Jadwal terbaik se-kawanan / terbaik milik satu partikel. |
| **Seeding** | Mengisi populasi awal dengan solusi heuristik, bukan solusi acak. |
| **Hill Climbing (HC)** | Pencarian lokal: coba satu perubahan kecil, terima hanya jika lebih baik. |
| **VM bottleneck** | VM yang task terakhirnya selesai paling lambat, yaitu penentu makespan. |
| **Success Rate** | Persentase task yang selesai sebelum atau tepat pada *deadline*. |

---

## 2. Sistem yang Disimulasikan

```mermaid
flowchart LR
    T["N task<br/>(panjang, arrival, deadline)"] --> S["Hybrid scheduler<br/>H-PSO / PSO-HC"]
    S -->|"mapping task → VM<br/>(3.000 FE, evaluator cepat)"| B["Jadwal terbaik"]
    B -->|"replay 1×"| C["CloudSim Plus<br/>2 DC · 10 host · 20 VM"]
    C --> M["Metrik: makespan, energi, biaya,<br/>CPU util, imbalance, success rate"]
```

Infrastruktur dan dataset **sama persis dengan tugas sebelumnya** (repo GSA vs TABWO), agar hasil dapat dibandingkan.

| Tipe VM | Jumlah | vCPU per VM | MIPS per vCPU | Total MIPS per VM |
| --- | ---: | ---: | ---: | ---: |
| `large` | 2 | 8 | 2.000 | 16.000 |
| `medium` | 6 | 4 | 1.500 | 6.000 |
| `small` | 12 | 2 | 1.000 | 2.000 |

- 2 datacenter × 5 host (2 small, 2 medium, 1 large). Total 64 vCPU, 92.000 MIPS. CloudSim *space-shared*, 1 task per vCPU (non-preemptive).
- **Dataset:** 32 workload berbasis GoCJ ([`Heuristik_meta_data/data`](Heuristik_meta_data/data)), dengan beban ≈ 2× kapasitas cluster.

| Wave | Instance | Ukuran N |
| --- | ---: | --- |
| 1 | 16 | 100–1.000 (kelipatan 100), 2.000, 3.000, 4.000, 5.000, 7.500, 10.000 |
| 2 | 8 | 100, 300, 600, 700, 900, 2.000, 3.000, 4.000 |
| 3 | 8 | 200, 300, 600, 800, 1.000, 3.000, 5.000, 10.000 |

- **Evaluator cepat:** selama pencarian, kandidat dinilai oleh [`ScheduleEvaluator`](src/main/java/ScheduleEvaluator.java) (selisih ≤ 0,2% dari CloudSim, diuji di [`ScheduleEvaluatorTest`](src/test/java/ScheduleEvaluatorTest.java)). Hanya jadwal terbaik yang di-*replay* di CloudSim Plus.

---

## 3. Algoritma Hybrid dengan Bahasa Sederhana

### 3.1 Inti bersama: PSO
Kedua hybrid memakai **satu kelas yang sama**, [`HybridPso.java`](src/main/java/HybridPso.java). Bedanya hanya pada hook yang diaktifkan, sehingga perbandingannya adil.

- **Representasi:** satu partikel = vektor desimal sepanjang N. `VM = floor(x)`, contohnya `x = [3.7, 12.2, 0.4]` → task 0 ke VM 3, task 1 ke VM 12, task 2 ke VM 0.
- **Update:** $v \leftarrow w v + c_1 r_1 (pBest - x) + c_2 r_2 (gBest - x)$, $x \leftarrow x + v$, dengan $w$ 0,9→0,4, $c_1 = c_2 = 1{,}496$, $|v| \le 2$.
- **Fitness (sama untuk keduanya):** $F = 0{,}5 \cdot M/M_{OLB} + 0{,}5 \cdot E/E_{OLB}$. OLB **hanya** dipakai sebagai konstanta normalisasi, bukan pembanding.
- Populasi 30, anggaran **3.000 FE**, antrean FCFS per VM.

### 3.2 Hybrid 1: H-PSO (Heuristik → Metaheuristik, *seeding*)
> Barut, C., & Fırıldak, K. (2025). *Hybrid Heuristic and Particle Swarm Optimization Approach to Cloud Task Scheduling.*
> Dicle University Journal of Engineering, 16(3), 549–558. https://doi.org/10.24012/dumf.1662221

**Ide:** jangan mulai dari acak. Buat dulu satu jadwal yang sudah seimbang dengan heuristik, lalu sebarkan ke populasi awal PSO.
Heuristiknya adalah **Load Coefficient (Algoritma 2 di paper)**, diimplementasikan di [`LoadCoefficientHeuristic.java`](src/main/java/LoadCoefficientHeuristic.java):

1. $LC = \sum \text{panjang task} / \sum \text{kapasitas VM}$ (Pers. 7), yaitu waktu sibuk ideal jika beban rata sempurna.
2. Kuota tiap VM: $LD_k = V_k \times LC$ (Pers. 8), sehingga VM cepat mendapat kuota lebih besar.
3. Urutkan task dari yang **terbesar**. Setiap task masuk ke VM pertama yang kuotanya masih cukup, lalu kuota dikurangi.
4. Jika tidak ada VM yang cukup, task masuk ke VM dengan **waktu selesai minimum** (*minimum completion time*).

**Seeding:** partikel #0 = jadwal LC persis. 50% partikel = LC + 10% task diacak. Sisanya acak untuk menjaga diversitas.
Setelah itu PSO berjalan **tanpa perubahan rumus apa pun**.

Contoh 10 task / 3 VM (juga diuji di [`LoadCoefficientHeuristicTest`](src/test/java/LoadCoefficientHeuristicTest.java)): LC = 9,9 s, heuristik menghasilkan makespan **10,4 s**, padahal rata-rata jadwal acak ≈ 19 s.

### 3.3 Hybrid 2: PSO-HC (Metaheuristik + *local search*)
> Dordaie, N., & Navimipour, N. J. (2018). *A hybrid particle swarm optimization and hill climbing algorithm for task scheduling in the cloud environments.*
> ICT Express, 4(4), 199–202. https://doi.org/10.1016/j.icte.2017.08.001

**Ide:** PSO menjelajah secara global, lalu hill climbing memoles solusi terbaik (gBest) secara lokal di setiap iterasi.

1. Update ke-30 partikel seperti PSO biasa (30 FE), lalu perbarui pBest dan gBest.
2. Pada gBest, cari **VM bottleneck**.
3. **Tetangga:** pindahkan 1 task acak dari VM bottleneck ke VM dengan beban relatif terkecil (50%) atau ke VM acak (50%).
4. **Terima hanya jika fitness membaik.** Ulangi 10× per iterasi (10 FE).
5. Perpindahan yang diterima ditulis kembali ke posisi gBest, sehingga seluruh kawanan ikut tertarik.

Karena evaluasi HC ikut dihitung, PSO-HC mendapat **74 iterasi** (30 + 10 FE per iterasi), sedangkan H-PSO mendapat 99 iterasi.

### 3.4 Klasifikasi pola hybrid
| Hybrid | Komponen heuristik | Komponen metaheuristik | Kapan heuristik bekerja |
|---|---|---|---|
| H-PSO | Load Coefficient + MCT | PSO | **Sekali, di awal** (inisialisasi populasi) |
| PSO-HC | Hill Climbing (bottleneck move) | PSO | **Setiap iterasi** (perbaikan lokal gBest) |

---

## 4. Rancangan Eksperimen

| Parameter | Nilai ([`config/params.properties`](config/params.properties)) |
| --- | --- |
| Populasi | 30 partikel (keduanya) |
| Anggaran | **3.000 FE** per run (termasuk evaluasi HC) |
| PSO | w 0,9 → 0,4 · c₁ = c₂ = 1,496 · v<sub>max</sub> = 2 |
| H-PSO | porsi seeding 50% · perturbasi 10% |
| PSO-HC | 10 tetangga HC per iterasi |
| Seed | 5 seed (N ≤ 1.000), 3 seed (N > 1.000), dengan seed identik untuk kedua algoritma |
| Total | **272 run** (136 H-PSO + 136 PSO-HC) di 32 instance |
| Uji statistik | Wilcoxon signed-rank berpasangan per instance (rata-rata seed), dua sisi |

---

## 5. Hasil Eksperimen

Semua angka diagregasi dari [`results/results_hybrid.csv`](results/results_hybrid.csv) oleh [`tools/aggregate_results.py`](tools/aggregate_results.py)
(rata-rata wave 1–3 dan seed per ukuran N). Angka **tebal** = lebih baik.

### 5.1 Tabel utama per ukuran N

| N | H-PSO makespan (s) | PSO-HC makespan (s) | Selisih | Energi H-PSO (Wh) | Energi PSO-HC (Wh) | Success H-PSO | Success PSO-HC | Waktu H-PSO (ms) | Waktu PSO-HC (ms) |
|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| **100** | 485,4 | **485,2** | 0,0% | **157,3** | 158,4 | **94,2**% | 94,1% | 78 | 46 |
| **200** | **544,6** | 558,4 | +2,5% | **206,7** | 212,6 | 86,0% | **89,4**% | 97 | 80 |
| **300** | **654,6** | 656,5 | +0,3% | **265,8** | 268,4 | 84,3% | **86,3**% | 132 | 112 |
| **400** | **713,9** | 731,6 | +2,4% | **306,2** | 311,1 | 78,8% | **81,0**% | 244 | 146 |
| **500** | **914,5** | 935,8 | +2,3% | **401,8** | 409,3 | 69,4% | **76,3**% | 201 | 179 |
| **600** | 997,4 | **990,4** | -0,7% | 443,5 | **443,1** | 66,8% | **71,5**% | 245 | 245 |
| **700** | **1.171,4** | 1.174,8 | +0,3% | **527,4** | 529,0 | 58,4% | **64,3**% | 285 | 263 |
| **800** | 1.318,5 | **1.296,6** | -1,7% | 599,1 | **594,8** | 55,7% | **59,0**% | 261 | 246 |
| **900** | **1.435,0** | 1.443,7 | +0,6% | **656,8** | 660,7 | 51,8% | **58,6**% | 310 | 278 |
| **1.000** | 1.667,1 | **1.647,1** | -1,2% | 764,1 | **760,1** | 47,8% | **53,9**% | 341 | 317 |
| **2.000** | **3.044,0** | 3.729,5 | +18,4% | **1.435,2** | 1.629,9 | 28,0% | **32,8**% | 680 | 696 |
| **3.000** | **4.390,9** | 6.843,1 | +35,8% | **2.096,3** | 2.786,1 | 21,5% | **26,9**% | 1.305 | 1.239 |
| **4.000** | **5.890,4** | 10.597,1 | +44,4% | **2.822,7** | 4.145,1 | 17,3% | **25,7**% | 1.652 | 1.626 |
| **5.000** | **7.223,9** | 13.278,8 | +45,6% | **3.475,2** | 5.178,0 | 14,5% | **24,0**% | 2.275 | 1.933 |
| **7.500** | **10.995,4** | 21.327,3 | +48,4% | **5.291,5** | 8.198,6 | 9,1% | **21,3**% | 3.319 | 3.294 |
| **10.000** | **14.563,4** | 29.523,9 | +50,7% | **7.026,3** | 11.235,7 | 7,3% | **19,0**% | 3.663 | 3.734 |

*Selisih = (PSO-HC − H-PSO) / PSO-HC. Positif berarti H-PSO lebih cepat.*

![Makespan vs jumlah task](results/charts/makespan_vs_tasks.svg)
![Selisih makespan](results/charts/gain_hpso_vs_psohc.svg)

**Dua rezim yang jelas:**
- **N ≤ 1.000: seri.** Selisih berada di −1,7% … +2,5% dan bergantian menang. Kedua hook sama efektif saat ruang solusi masih kecil.
- **N ≥ 2.000: H-PSO dominan.** Selisihnya membesar dari 18% (N = 2.000) hingga **51% (N = 10.000)**.

### 5.2 Energi, utilisasi CPU, dan keseimbangan beban (N = 10.000)

| Metrik | H-PSO | PSO-HC |
|---|---:|---:|
| Energi (Wh) | **7.026,3** | 11.235,7 |
| Biaya listrik ($) | **8,78** | 14,04 |
| Utilisasi CPU | **97,7%** | 48,2% |
| Load imbalance | **0,03** | 1,09 |
| Rata-rata response time (s) | **3.477** | 6.777 |

![Energi vs jumlah task](results/charts/energy_vs_tasks.svg)

Jadwal H-PSO hampir sempurna rata (imbalance 0,03, CPU 98% sibuk), sehingga daya *idle* yang terbuang kecil.
PSO-HC pada N besar masih membawa banyak sisa jadwal acak: separuh kapasitas CPU menganggur menunggu VM bottleneck selesai.

### 5.3 Trade-off: success rate (deadline)

![Success rate vs jumlah task](results/charts/success_rate_vs_tasks.svg)

PSO-HC memiliki success rate **lebih tinggi di 31/32 instance** (rata-rata 55,5% vs 49,9%, `p < 0,0001`).
Yang pasti: fitness kedua algoritma **tidak memuat deadline**, sehingga metrik ini tidak dioptimasi.
Dugaan kami (belum diuji): H-PSO memadatkan semua VM hingga penuh untuk meminimalkan waktu selesai task terakhir, sehingga sebagian task
pendek mengantre lebih lama dan melewati deadline. Sebaliknya, jadwal PSO-HC yang lebih "longgar" membiarkan lebih banyak task pendek berjalan cepat. Jika SLA adalah prioritas, fitness perlu ditambah komponen deadline
(lihat [Batasan](#8-batasan-yang-harus-disebut-saat-presentasi)).

### 5.4 Uji signifikansi (Wilcoxon signed-rank, berpasangan per instance)

Dari [`results/summary_wilcoxon.csv`](results/summary_wilcoxon.csv):

| Kelompok | Metrik | n | H-PSO lebih baik | p-value | Kesimpulan |
|---|---|---:|---:|---:|---|
| Semua N | Makespan | 32 | 20 | **0,0042** | H-PSO signifikan lebih baik |
| Semua N | Energi | 32 | 27 | **0,0003** | H-PSO signifikan lebih baik |
| Semua N | Success rate | 32 | 1 | **< 0,0001** | PSO-HC signifikan lebih baik |
| N ≤ 1.000 | Makespan | 20 | 8 | 0,82 | **Tidak berbeda nyata** |
| N ≥ 2.000 | Makespan | 12 | 12 | **0,0022** | H-PSO signifikan lebih baik |

### 5.5 Kurva konvergensi

![Kurva konvergensi](results/charts/convergence_n1000_n5000.svg)

- **H-PSO** sudah berada di fitness rendah sejak FE ke-30 (hasil seeding), lalu PSO menyempurnakannya beberapa persen.
- **PSO-HC** mulai dari fitness acak (≈ 1,9) dan turun curam karena HC terus memangkas bottleneck.
  Pada N = 1.000 ia **baru menyusul di akhir anggaran**. Pada N = 5.000 kurvanya masih jauh di atas saat 3.000 FE habis.
  HC hanya memindahkan 1 task per evaluasi (≈ 740 langkah total), tidak cukup untuk merapikan ribuan task yang salah tempat.

### 5.6 Waktu komputasi
Keduanya praktis setara (≤ 3,7 detik pada N = 10.000), karena biaya didominasi oleh 3.000 evaluasi fitness yang jumlahnya sama.
Heuristik LC hanya satu lintasan O(N log N + N·m), jadi biaya seeding H-PSO dapat diabaikan.

---

## 6. Kesimpulan

1. **H-PSO adalah hybrid yang unggul** untuk objektif makespan dan energi: menang di 20/32 instance (makespan, `p = 0,0042`)
   dan 27/32 instance (energi, `p = 0,0003`).
2. **Pada N ≤ 1.000 kedua hybrid setara** (`p = 0,82`). Memilih salah satunya tidak memberi perbedaan berarti.
3. **Pada N ≥ 2.000 H-PSO menang mutlak (12/12)** dengan makespan 18–51% lebih kecil dan energi 12–37% lebih hemat.
4. **Mengapa?** Dengan anggaran evaluasi terbatas, **titik awal yang cerdas** (seeding) lebih berharga daripada perbaikan lokal kecil.
   Seeding langsung menaruh kawanan di "lembah" yang benar. Hill climbing harus merangkak ke sana satu task demi satu task.
5. **Trade-off:** PSO-HC unggul dalam success rate deadline (31/32 instance), karena deadline tidak termasuk dalam fitness.

---

## 7. Pertanyaan yang Mungkin Muncul

- **Apakah H-PSO sama dengan "Min-Min → PSO"?**
  Tidak persis. Heuristik di paper Barut & Fırıldak adalah *Load Coefficient*: kuota beban sebanding kapasitas VM, dengan task terbesar
  ditempatkan dulu. Langkah cadangannya memang memilih VM dengan *minimum completion time*, yang merupakan inti dari keluarga Min-Min.
- **Mengapa PSO-HC tidak lebih baik padahal ada perbaikan lokal di setiap iterasi?**
  HC mendapat ≈ 740 langkah. Setiap langkah memindahkan 1 task. Dengan 10.000 task yang mulai dari posisi acak, jumlah langkah itu
  terlalu sedikit. Pada N kecil, 740 langkah sudah cukup, sehingga hasilnya setara dengan H-PSO.
- **Apakah perbandingannya adil?**
  Ya. Inti PSO, parameter, fitness, seed, dan anggaran FE identik (diuji di [`HybridPsoTest`](src/test/java/HybridPsoTest.java)).
  Evaluasi HC ikut dihitung dalam 3.000 FE.
- **Mengapa OLB masih ada di kode?**
  Hanya sebagai konstanta normalisasi fitness (M<sub>OLB</sub>, E<sub>OLB</sub>), sama seperti pada tugas sebelumnya. OLB tidak dilaporkan sebagai pembanding.

---

## 8. Batasan yang Harus Disebut Saat Presentasi

- **PSO-HC mengikuti ide umum Dordaie & Navimipour (2018)**, yaitu PSO global + hill climbing lokal di sekitar solusi terbaik.
  Operator tetangga (pindah 1 task dari VM bottleneck) dan jumlah tetangga per iterasi (10) adalah **rancangan kami**,
  dan perlu dicocokkan dengan full text paper.
- **Detail H-PSO yang tidak disebut di paper:** porsi seeding (50%), perturbasi (10%), urutan pemindaian VM (kapasitas terbesar dulu), dan
  kapasitas VM = vCPU × MIPS.
- **Fitness tidak memuat deadline**, sehingga success rate tidak dioptimasi (lihat 5.3).
- **Satu konfigurasi parameter** (tanpa *tuning*), dan **anggaran FE tetap 3.000** untuk semua N. Dengan anggaran lebih besar,
  PSO-HC kemungkinan menutup celah pada N besar.
- Tidak ada model kegagalan VM.

---

## 9. Explainer 3D Interaktif

[`presentation/index.html`](presentation/index.html) adalah presentasi berbentuk **dunia 3D interaktif** (Three.js, dibundel offline di
`presentation/lib/`). Kamera terbang di antara 10 bab:

| Bab | Isi | Interaksi |
|---|---|---|
| 0 Pembuka | Dua datacenter 3D, sumber paper | putar/zoom |
| 1 Masalah | Task = balok, tinggi = durasi, bidang merah = makespan | acak jadwal, **klik balok** untuk memindahkannya |
| 2 Inti PSO | Kawanan partikel di *fitness landscape* 3D | jalankan/langkah, ganti seed (terjebak vs lolos) |
| 3 H-PSO ① | Heuristik LC: kotak kuota, task terbesar dulu | langkah demi langkah + log keputusan |
| 4 H-PSO ② | Seeding vs kawanan tanpa seeding | slider porsi seeding |
| 5 PSO-HC ① | Hill climbing di VM bottleneck | coba tetangga, terima/tolak dianimasikan |
| 6 PSO-HC ② | HC di landscape: probe hijau/merah | slider tetangga per iterasi |
| 7 Balapan live | Kedua hybrid berjalan di workload asli (N 300–5.000) | pilih N, seed, kecepatan |
| 8 Hasil CloudSim | Menara 3D per N untuk 5 metrik | hover angka, ganti metrik/skala |
| 9 Pemenang | Podium, trofi, statistik akhir, kurva konvergensi | — |

Navigasi: `←` `→` atau rail di bawah, geser mouse untuk memutar kamera, scroll untuk zoom. Semua visualisasi digambar oleh kode
dari data hasil CloudSim. Simulator di bab 7 adalah port JavaScript dari logika Java yang sama (fitness = makespan).

---

## 10. Cara Menjalankan

```powershell
# 1. Unit test (10 test)
mvn clean test

# 2. Eksperimen penuh (kedua hybrid, wave 1-3, ~15 menit). --fresh menghapus hasil lama
mvn compile exec:java "-Dexec.args=--fresh"
#    contoh lain: "-Dexec.args=--waves 1"  atau  "-Dexec.args=--workload wave1/workload_500.csv"

# 3. Agregasi + Wilcoxon, grafik README, lalu bangun ulang presentasi
python tools/aggregate_results.py
python tools/plot_charts.py
python tools/build_presentation.py
```

### Struktur Folder
```text
├── config/params.properties        Parameter PSO inti, H-PSO, PSO-HC
├── data/wave_manifest.csv          Daftar 32 instance (wave 1–3)
├── Heuristik_meta_data/            Dataset workload + generator (sama dengan tugas sebelumnya)
├── src/main/java/
│   ├── HybridPso.java              Inti PSO + hook seeding (H-PSO) + hook hill climbing (PSO-HC)
│   ├── LoadCoefficientHeuristic.java  Heuristik seeding Barut & Fırıldak (Alg. 2)
│   ├── ExperimentRunner.java, Main.java  Orkestrasi multi-wave multi-seed + replay CloudSim Plus
│   └── ScheduleEvaluator.java, MetricsCalculator.java, DatacenterFactory.java, ...
├── src/test/java/                  10 unit test JUnit 5
├── tools/                          aggregate_results.py · plot_charts.py · build_presentation.py
├── results/
│   ├── results_hybrid.csv          272 baris hasil mentah
│   ├── summary_by_size.csv · summary_by_instance.csv · summary_wilcoxon.csv
│   ├── charts/                     Grafik SVG README
│   └── convergence/                Fitness gBest per iterasi per run
└── presentation/                   Explainer 3D (index.html, template.html, lib/three.min.js)
```
