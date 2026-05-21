<?php
require_once __DIR__ . '/vendor/autoload.php';

/**
 * Erzeugt das EAN-Scanntableau als PDF-Binary-String.
 * 3 Spalten × 8 Zeilen pro Seite, EAN-13/EAN-8 Barcodes via TCPDF.
 * Wenn kiste_nr-Felder vorhanden und > 0, werden Kisten-Header eingefügt.
 */
function generateTableauPdf(array $items, string $lieferant, string $lieferdatum, string $rolliNr = '', array $kisteScanMap = []): string
{
    $COLS    = 3;
    $ROWS    = 8;
    $perPage = $COLS * $ROWS;

    $d = DateTime::createFromFormat('Y-m-d', $lieferdatum);
    $datumDE = $d ? $d->format('d.m.Y') : $lieferdatum;

    // Kisten-Gruppierung bestimmen
    $useKisten = false;
    foreach ($items as $item) {
        if ((int)($item['kiste_nr'] ?? 0) > 0) { $useKisten = true; break; }
    }

    if ($useKisten) {
        // Items nach Kiste gruppieren
        $byKiste = [];
        foreach ($items as $item) {
            $nr = (int)($item['kiste_nr'] ?? 0);
            $byKiste[$nr][] = $item;
        }
        ksort($byKiste);
        // Flache Sequenz mit Kisten-Trennern aufbauen
        $sequence = [];
        foreach ($byKiste as $nr => $kitems) {
            $sequence[] = ['__header__' => true, 'kiste_nr' => $nr, 'count' => count($kitems)];
            foreach ($kitems as $item) {
                $sequence[] = $item;
            }
        }
    } else {
        $sequence = $items;
    }

    $pdf = new TCPDF('P', 'mm', 'A4', true, 'UTF-8');
    $pdf->SetCreator('Wareneingang Scanner');
    $pdf->SetTitle('EAN-Scanntableau');
    $pdf->setPrintHeader(false);
    $pdf->setPrintFooter(false);
    $pdf->SetMargins(6, 6, 6);
    $pdf->SetAutoPageBreak(false);
    $pdf->SetFont('helvetica', '', 8);

    $pageW  = 210 - 12;
    $pageH  = 297 - 12;
    $headerH = 8;
    $gridH  = $pageH - $headerH - 2;
    $cellW  = $pageW / $COLS;
    $cellH  = $gridH / $ROWS;

    $rolliPart = $rolliNr ? "  |  Rolli: $rolliNr" : '';

    // Alle echten Artikel (ohne Header-Marker) zählen für Gesamtseitenzahl
    $realItems = array_values(array_filter($sequence, fn($e) => empty($e['__header__'])));
    $totalItems = count($realItems);
    $totalPages = max(1, (int)ceil(($totalItems + count(array_filter($sequence, fn($e) => !empty($e['__header__'])))) / $perPage));
    // Exakte Seitenzahl via Simulation
    $totalPages = computePageCount($sequence, $COLS, $ROWS);

    $pageNum   = 0;
    $pos       = 0;       // Position in $sequence
    $slotIndex = 0;       // aktueller Slot auf der Seite (0..perPage-1)
    $lfdNr     = 0;       // laufende Nummer über alle Artikel

    $startX = $startY = $gridY = null;

    while ($pos < count($sequence)) {
        // Neue Seite beginnen wenn nötig
        if ($slotIndex === 0) {
            $pageNum++;
            $pdf->AddPage();
            $startX = $pdf->GetX();
            $startY = $pdf->GetY();

            // Kopfzeile
            $pdf->SetFont('helvetica', 'B', 9);
            $pdf->SetFillColor(230, 230, 230);
            $pdf->Cell($pageW, $headerH,
                "EAN-Scanntableau  |  Lieferant: $lieferant  |  Datum: $datumDE$rolliPart  |  Seite $pageNum/$totalPages",
                1, 1, 'C', true);
            $pdf->SetFont('helvetica', '', 7);
            $gridY = $startY + $headerH + 1;

            // Alle Rahmen für diese Seite vorzeichnen
            for ($r = 0; $r < $ROWS; $r++) {
                for ($c = 0; $c < $COLS; $c++) {
                    $pdf->Rect($startX + $c * $cellW, $gridY + $r * $cellH, $cellW, $cellH, 'D');
                }
            }
        }

        $entry = $sequence[$pos];

        if (!empty($entry['__header__'])) {
            // Kisten-Header: belegt einen ganzen Slot als farbige Zeile (3 Spalten = 1 Slot-Reihe)
            $row = (int)($slotIndex / $COLS);
            $col = $slotIndex % $COLS;

            // Wenn der Header nicht am Zeilenanfang ist, fehlende Slots überspringen
            if ($col !== 0) {
                $slotIndex += ($COLS - $col);
                if ($slotIndex >= $perPage) { $slotIndex = 0; }
                continue; // neu evaluieren
            }

            $cy = $gridY + $row * $cellH;
            $pdf->SetFillColor(200, 220, 255);
            $pdf->Rect($startX, $cy, $pageW, $cellH, 'F');
            $pdf->SetXY($startX + 2, $cy + ($cellH / 2) - 3);
            $pdf->SetFont('helvetica', 'B', 9);
            $nr = $entry['kiste_nr'];
            $scans = isset($kisteScanMap[$nr]) ? $kisteScanMap[$nr] : $entry['count'];
            $pdf->Cell($pageW - 4, 6,
                "📦  Kiste $nr   ($scans Scans · " . $entry['count'] . " Positionen)",
                0, 0, 'L');
            $pdf->SetFont('helvetica', '', 7);

            // Header belegt eine volle Zeile = $COLS Slots
            $slotIndex += $COLS;
            if ($slotIndex >= $perPage) { $slotIndex = 0; }
            $pos++;
            continue;
        }

        // Normaler Artikel-Slot
        $lfdNr++;
        $row = (int)($slotIndex / $COLS);
        $col = $slotIndex % $COLS;
        $cx  = $startX + $col * $cellW;
        $cy  = $gridY  + $row * $cellH;

        $ean   = $entry['ean'];
        $name  = $entry['article_name'] ?? '';
        $menge = (int)($entry['menge'] ?? 1);

        // lfd. Nr
        $pdf->SetXY($cx + 1, $cy + 1);
        $pdf->SetFont('helvetica', '', 6);
        $pdf->Cell($cellW - 2, 3, "$lfdNr.", 0, 0, 'L');

        // Barcode
        $bcType = (strlen($ean) === 8) ? 'EAN8' : 'EAN13';
        $bcW    = $cellW * 0.78;
        $bcH    = $cellH * 0.42;
        $bcX    = $cx + ($cellW - $bcW) / 2;
        $bcY    = $cy + 4;
        try {
            $pdf->write1DBarcode(
                $ean, $bcType,
                $bcX, $bcY, $bcW, $bcH,
                0.4,
                ['stretch' => false, 'fitwidth' => true, 'cellfitscale' => 1,
                 'hpadding' => 0, 'vpadding' => 0,
                 'fgcolor' => [0,0,0], 'bgcolor' => false,
                 'text' => true, 'font' => 'helvetica', 'fontsize' => 6,
                 'stretchtext' => 4]
            );
        } catch (Exception $e) {
            $pdf->SetXY($cx + 1, $bcY + 2);
            $pdf->SetFont('helvetica', 'B', 7);
            $pdf->Cell($cellW - 2, 4, $ean, 0, 0, 'C');
        }

        // Artikelname
        $nameY = $cy + $bcH + 6;
        $pdf->SetXY($cx + 1, $nameY);
        $pdf->SetFont('helvetica', '', 6);
        $pdf->Cell($cellW - 2, 3,
            mb_strlen($name) > 28 ? mb_substr($name, 0, 27) . '…' : $name,
            0, 0, 'C');

        // Menge
        $pdf->SetXY($cx + 1, $cy + $cellH - 4);
        $pdf->SetFont('helvetica', 'B', 7);
        $pdf->Cell($cellW - 2, 3, "Menge: $menge", 0, 0, 'R');

        $slotIndex++;
        if ($slotIndex >= $perPage) { $slotIndex = 0; }
        $pos++;
    }

    return $pdf->Output('', 'S');
}

/** Simuliert den Durchlauf um die genaue Seitenzahl zu ermitteln. */
function computePageCount(array $sequence, int $COLS, int $ROWS): int
{
    $perPage   = $COLS * $ROWS;
    $pages     = 0;
    $slotIndex = 0;
    $i = 0;
    while ($i < count($sequence)) {
        if ($slotIndex === 0) $pages++;
        $entry = $sequence[$i];
        if (!empty($entry['__header__'])) {
            $col = $slotIndex % $COLS;
            if ($col !== 0) {
                $slotIndex += ($COLS - $col);
                if ($slotIndex >= $perPage) { $slotIndex = 0; }
                continue; // Header ohne $i++ neu prüfen
            }
            $slotIndex += $COLS;
        } else {
            $slotIndex++;
        }
        if ($slotIndex >= $perPage) { $slotIndex = 0; }
        $i++;
    }
    return max(1, $pages);
}
