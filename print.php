<?php
$sessionId = trim($_GET['session_id'] ?? '');
if (!$sessionId) {
    http_response_code(400);
    die('Missing session_id');
}

require_once 'config.php';

try {
    $pdo = new PDO(
        "mysql:host={$db_host};dbname={$db_name};charset=utf8mb4",
        $db_user,
        $db_pass,
        [PDO::ATTR_ERRMODE => PDO::ERRMODE_EXCEPTION]
    );
} catch (PDOException $e) {
    http_response_code(500);
    die('DB connection failed: ' . htmlspecialchars($e->getMessage()));
}

$stmt = $pdo->prepare(
    "SELECT ean, article_name, menge, lieferant, lieferdatum
     FROM scan_sessions
     WHERE session_id = ?
     ORDER BY id ASC"
);
$stmt->execute([$sessionId]);
$rows = $stmt->fetchAll(PDO::FETCH_ASSOC);

if (!$rows) {
    http_response_code(404);
    die('Session not found or empty');
}

$lieferant   = htmlspecialchars($rows[0]['lieferant'] ?? '');
$lieferdatum = $rows[0]['lieferdatum'] ?? '';
if ($lieferdatum) {
    $d = DateTime::createFromFormat('Y-m-d', $lieferdatum);
    $lieferdatum = $d ? $d->format('d.m.Y') : htmlspecialchars($lieferdatum);
}

$items = [];
foreach ($rows as $i => $row) {
    $items[] = [
        'nr'           => $i + 1,
        'ean'          => htmlspecialchars($row['ean']),
        'article_name' => htmlspecialchars($row['article_name'] ?? ''),
        'menge'        => (int)$row['menge'],
    ];
}

$totalItems  = count($items);
$COLS        = 3;
$ROWS        = 8;
$perPage     = $COLS * $ROWS;
$totalPages  = max(1, (int)ceil($totalItems / $perPage));
?><!DOCTYPE html>
<html lang="de">
<head>
<meta charset="UTF-8">
<title>EAN-Scanntableau – <?= htmlspecialchars($sessionId) ?></title>
<script src="https://cdn.jsdelivr.net/npm/jsbarcode@3.11.6/dist/JsBarcode.all.min.js"></script>
<style>
* { box-sizing: border-box; margin: 0; padding: 0; }

body {
    font-family: Arial, sans-serif;
    font-size: 11px;
    background: #f4f4f4;
}

/* ---- screen toolbar ---- */
.toolbar {
    background: #333;
    color: #fff;
    padding: 10px 16px;
    display: flex;
    align-items: center;
    gap: 12px;
}
.toolbar h1 { font-size: 16px; flex: 1; }
.btn-print {
    background: #0078d4;
    color: #fff;
    border: none;
    padding: 8px 18px;
    font-size: 14px;
    border-radius: 4px;
    cursor: pointer;
}
.btn-print:hover { background: #005fa3; }

/* ---- page ---- */
.page {
    width: 210mm;
    min-height: 297mm;
    background: #fff;
    margin: 16px auto;
    padding: 10mm 8mm;
    border: 1px solid #ccc;
    page-break-after: always;
}
.page:last-of-type { page-break-after: auto; }

.page-header {
    border-bottom: 2px solid #000;
    padding-bottom: 4px;
    margin-bottom: 6px;
    display: flex;
    justify-content: space-between;
    align-items: baseline;
    font-size: 10px;
    font-weight: bold;
}
.page-header .title { font-size: 13px; }

/* ---- grid ---- */
.grid {
    display: grid;
    grid-template-columns: repeat(3, 1fr);
    gap: 4px;
    flex: 1;
}

.cell {
    border: 1px solid #555;
    padding: 3px 4px;
    position: relative;
    min-height: 30mm;
    display: flex;
    flex-direction: column;
    align-items: center;
    overflow: hidden;
}

.cell-nr {
    position: absolute;
    top: 2px;
    left: 3px;
    font-size: 8px;
    color: #555;
    font-weight: bold;
}

.cell-menge {
    position: absolute;
    bottom: 2px;
    right: 3px;
    font-size: 10px;
    font-weight: bold;
    color: #000;
}

.cell svg {
    margin-top: 12px;
    max-width: 100%;
    height: 18mm;
}

.cell-ean {
    font-size: 9px;
    font-family: monospace;
    margin-top: 2px;
    letter-spacing: 1px;
}

.cell-name {
    font-size: 8px;
    color: #333;
    text-align: center;
    margin-top: 2px;
    max-width: 100%;
    overflow: hidden;
    white-space: nowrap;
    text-overflow: ellipsis;
}

.cell-empty {
    border: 1px dashed #ccc;
    min-height: 30mm;
}

/* ---- print styles ---- */
@media print {
    body { background: #fff; }
    .toolbar { display: none !important; }
    .page {
        margin: 0;
        border: none;
        padding: 8mm 6mm;
        width: 100%;
        min-height: 0;
    }
}
</style>
</head>
<body>

<div class="toolbar">
    <h1>EAN-Scanntableau &nbsp;|&nbsp; Lieferant: <?= $lieferant ?> &nbsp;|&nbsp; Datum: <?= $lieferdatum ?></h1>
    <button class="btn-print" onclick="window.print()">🖨 Drucken</button>
</div>

<?php for ($page = 0; $page < $totalPages; $page++): ?>
<div class="page">
    <div class="page-header">
        <span class="title">EAN-Scanntableau</span>
        <span>Lieferant: <?= $lieferant ?></span>
        <span>Datum: <?= $lieferdatum ?></span>
        <span>Seite <?= $page + 1 ?>/<?= $totalPages ?></span>
    </div>
    <div class="grid">
        <?php
        $start = $page * $perPage;
        for ($i = 0; $i < $perPage; $i++):
            $idx = $start + $i;
            if ($idx < $totalItems):
                $item = $items[$idx];
                $svgId = 'bc_' . $item['nr'];
        ?>
        <div class="cell">
            <span class="cell-nr"><?= $item['nr'] ?>.</span>
            <svg id="<?= $svgId ?>"></svg>
            <span class="cell-ean"><?= $item['ean'] ?></span>
            <?php if ($item['article_name']): ?>
            <span class="cell-name" title="<?= $item['article_name'] ?>"><?= $item['article_name'] ?></span>
            <?php endif; ?>
            <span class="cell-menge">Menge: <?= $item['menge'] ?></span>
        </div>
        <?php else: ?>
        <div class="cell-empty"></div>
        <?php endif; endfor; ?>
    </div>
</div>
<?php endfor; ?>

<script>
(function() {
    var items = <?= json_encode(array_map(fn($it) => ['nr' => $it['nr'], 'ean' => $it['ean']], $items)) ?>;
    items.forEach(function(item) {
        var el = document.getElementById('bc_' + item.nr);
        if (!el) return;
        try {
            JsBarcode(el, item.ean, {
                format: item.ean.length === 8 ? 'EAN8' : 'EAN13',
                width: 1.4,
                height: 55,
                displayValue: false,
                margin: 2
            });
        } catch(e) {
            JsBarcode(el, item.ean, {
                format: 'CODE128',
                width: 1.2,
                height: 50,
                displayValue: false,
                margin: 2
            });
        }
    });
})();
</script>
</body>
</html>
