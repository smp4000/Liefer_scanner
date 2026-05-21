<?php
header('Content-Type: application/json');
header('Access-Control-Allow-Origin: *');
header('Access-Control-Allow-Methods: GET, POST, OPTIONS');
header('Access-Control-Allow-Headers: Content-Type');

if ($_SERVER['REQUEST_METHOD'] === 'OPTIONS') {
    exit(0);
}

require_once 'config.php';

$action = $_GET['action'] ?? '';

try {
    $pdo = new PDO(
        "mysql:host={$db_host};dbname={$db_name};charset=utf8mb4",
        $db_user,
        $db_pass,
        [PDO::ATTR_ERRMODE => PDO::ERRMODE_EXCEPTION]
    );
} catch (PDOException $e) {
    http_response_code(500);
    echo json_encode(['error' => 'DB connection failed: ' . $e->getMessage()]);
    exit;
}

switch ($action) {

    case 'setup':
        try {
            $pdo->exec("CREATE TABLE IF NOT EXISTS scan_sessions (
                id INT AUTO_INCREMENT PRIMARY KEY,
                session_id VARCHAR(36) NOT NULL,
                ean VARCHAR(20) NOT NULL,
                article_name VARCHAR(255),
                menge INT DEFAULT 1,
                lieferant VARCHAR(255),
                lieferdatum DATE,
                rolli_nr VARCHAR(100),
                created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
            // Spalte nachrüsten falls Tabelle bereits existiert
            try {
                $pdo->exec("ALTER TABLE scan_sessions ADD COLUMN IF NOT EXISTS rolli_nr VARCHAR(100)");
            } catch (PDOException $ignored) {}
            try {
                $pdo->exec("ALTER TABLE scan_sessions ADD COLUMN IF NOT EXISTS kiste_nr INT DEFAULT 0");
            } catch (PDOException $ignored) {}
            $pdo->exec("CREATE TABLE IF NOT EXISTS scan_session_meta (
                session_id  VARCHAR(36) PRIMARY KEY,
                scan_count  INT DEFAULT 0,
                kiste_scans TEXT,
                created_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
            echo json_encode(['success' => true, 'message' => 'Table created']);
        } catch (PDOException $e) {
            http_response_code(500);
            echo json_encode(['error' => $e->getMessage()]);
        }
        break;

    case 'lookup':
        $ean = trim($_GET['ean'] ?? '');
        if (!preg_match('/^\d{8}$|^\d{13}$/', $ean)) {
            echo json_encode(['found' => false, 'ean' => $ean, 'article_name' => null]);
            break;
        }
        try {
            $stmt = $pdo->prepare(
                "SELECT a.article_name, e.quantity
                 FROM tms_artikel_eans e
                 JOIN tms_artikels a ON a.tmsNo = e.tmsNo
                 WHERE e.ean = ? AND e.deleted_at IS NULL AND a.deleted_at IS NULL
                 LIMIT 1"
            );
            $stmt->execute([$ean]);
            $row = $stmt->fetch(PDO::FETCH_ASSOC);
            if ($row) {
                echo json_encode([
                    'found'        => true,
                    'ean'          => $ean,
                    'article_name' => $row['article_name'],
                    'quantity'     => max(1, (int)$row['quantity']),
                ]);
            } else {
                echo json_encode(['found' => false, 'ean' => $ean, 'article_name' => null, 'quantity' => 1]);
            }
        } catch (PDOException $e) {
            http_response_code(500);
            echo json_encode(['error' => $e->getMessage()]);
        }
        break;

    case 'save':
        $body = file_get_contents('php://input');
        $data = json_decode($body, true);
        if (!$data || empty($data['session_id']) || empty($data['items'])) {
            http_response_code(400);
            echo json_encode(['error' => 'Invalid request body']);
            break;
        }
        $sessionId      = $data['session_id'];
        $lieferant      = $data['lieferant']   ?? '';
        $lieferdatum    = $data['lieferdatum'] ?? date('Y-m-d');
        $rolliNr        = $data['rolli_nr']    ?? '';
        $scanCount      = (int)($data['scan_count'] ?? 0);
        $kisteScanCounts = $data['kiste_scan_counts'] ?? [];
        $items          = $data['items'];
        // Tabelle anlegen falls noch nicht vorhanden (Migration ohne setup-Aufruf)
        $pdo->exec("CREATE TABLE IF NOT EXISTS scan_session_meta (
            session_id  VARCHAR(36) PRIMARY KEY,
            scan_count  INT DEFAULT 0,
            kiste_scans TEXT,
            created_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");

        try {
            $pdo->beginTransaction();
            $pdo->prepare("DELETE FROM scan_sessions WHERE session_id = ?")->execute([$sessionId]);
            $pdo->prepare("DELETE FROM scan_session_meta WHERE session_id = ?")->execute([$sessionId]);
            $stmt = $pdo->prepare(
                "INSERT INTO scan_sessions (session_id, ean, article_name, menge, lieferant, lieferdatum, rolli_nr, kiste_nr)
                 VALUES (?, ?, ?, ?, ?, ?, ?, ?)"
            );
            foreach ($items as $item) {
                $stmt->execute([
                    $sessionId,
                    $item['ean'],
                    $item['article_name'] ?? null,
                    $item['menge'] ?? 1,
                    $lieferant,
                    $lieferdatum,
                    $rolliNr,
                    $item['kiste_nr'] ?? 0,
                ]);
            }
            // Scan-Zähler speichern
            $kisteScansJson = json_encode($kisteScanCounts);
            $pdo->prepare("INSERT INTO scan_session_meta (session_id, scan_count, kiste_scans) VALUES (?,?,?)")
                ->execute([$sessionId, $scanCount, $kisteScansJson]);
            $pdo->commit();
            echo json_encode(['success' => true]);
        } catch (PDOException $e) {
            $pdo->rollBack();
            http_response_code(500);
            echo json_encode(['error' => $e->getMessage()]);
        }
        break;

    case 'history':
        try {
            $stmt = $pdo->query(
                "SELECT session_id, lieferant, lieferdatum,
                        COUNT(*) AS positions,
                        MAX(created_at) AS created_at
                 FROM scan_sessions
                 GROUP BY session_id, lieferant, lieferdatum
                 ORDER BY created_at DESC
                 LIMIT 20"
            );
            $rows = $stmt->fetchAll(PDO::FETCH_ASSOC);
            echo json_encode(['success' => true, 'sessions' => $rows]);
        } catch (PDOException $e) {
            http_response_code(500);
            echo json_encode(['error' => $e->getMessage()]);
        }
        break;

    case 'email':
        $sessionId = trim($_GET['session_id'] ?? '');
        if (!$sessionId) {
            http_response_code(400);
            echo json_encode(['error' => 'session_id fehlt']);
            break;
        }
        try {
            $stmt = $pdo->prepare(
                "SELECT ean, article_name, menge, lieferant, lieferdatum, rolli_nr, kiste_nr
                 FROM scan_sessions WHERE session_id = ? ORDER BY kiste_nr ASC, id ASC"
            );
            $stmt->execute([$sessionId]);
            $rows = $stmt->fetchAll(PDO::FETCH_ASSOC);

            if (!$rows) {
                http_response_code(404);
                echo json_encode(['error' => 'Session nicht gefunden']);
                break;
            }

            $lieferant   = $rows[0]['lieferant'] ?? '';
            $lieferdatum = $rows[0]['lieferdatum'] ?? date('Y-m-d');
            $rolliNr     = $rows[0]['rolli_nr'] ?? '';
            $d = DateTime::createFromFormat('Y-m-d', $lieferdatum);
            $datumDE = $d ? $d->format('d.m.Y') : $lieferdatum;

            // Scan-Zähler laden
            $metaStmt = $pdo->prepare("SELECT scan_count, kiste_scans FROM scan_session_meta WHERE session_id = ?");
            $metaStmt->execute([$sessionId]);
            $meta = $metaStmt->fetch(PDO::FETCH_ASSOC);
            $totalScanCount = $meta ? (int)$meta['scan_count'] : count($rows);
            $kisteScanCounts = ($meta && $meta['kiste_scans']) ? json_decode($meta['kiste_scans'], true) : [];
            // kisteScanCounts: array of {kiste_nr, scans}
            $kisteScanMap = [];
            foreach ($kisteScanCounts as $entry) {
                $kisteScanMap[(int)($entry['kiste_nr'] ?? 0)] = (int)($entry['scans'] ?? 0);
            }

            require_once __DIR__ . '/PdfTableau.php';
            $pdfData = generateTableauPdf($rows, $lieferant, $lieferdatum, $rolliNr, $kisteScanMap);

            require_once __DIR__ . '/vendor/autoload.php';
            require_once __DIR__ . '/mail_config.php';

            $mail = new PHPMailer\PHPMailer\PHPMailer(true);
            $mail->isSMTP();
            $mail->Host       = $mail_host;
            $mail->SMTPAuth   = true;
            $mail->Username   = $mail_username;
            $mail->Password   = $mail_password;
            $mail->SMTPSecure = PHPMailer\PHPMailer\PHPMailer::ENCRYPTION_SMTPS;
            $mail->Port       = $mail_port;
            $mail->CharSet    = 'UTF-8';

            $mail->setFrom($mail_from, $mail_from_name);
            $mail->addAddress($mail_to);

            $rolliInfo = $rolliNr ? " | Rolli: $rolliNr" : '';

            // Kisten zählen
            $kistenNrs = array_unique(array_filter(array_column($rows, 'kiste_nr'), fn($n) => (int)$n > 0));
            $kistenCount = count($kistenNrs);
            $kistenInfo = $kistenCount > 0 ? " | $kistenCount Kisten" : '';

            $mail->Subject = "Wareneingang: $lieferant – $datumDE$rolliInfo ($totalScanCount Scans$kistenInfo)";
            $mail->isHTML(true);

            $kistenDetail = '';
            if ($kistenCount > 0) {
                $byKiste = [];
                foreach ($rows as $r) {
                    $k = (int)$r['kiste_nr'];
                    $byKiste[$k][] = $r;
                }
                $kistenDetail = '<li><b>Kisten:</b><ul>';
                ksort($byKiste);
                foreach ($byKiste as $nr => $kitems) {
                    $label = $nr > 0 ? "Kiste $nr" : "Ohne Kiste";
                    $scans = isset($kisteScanMap[$nr]) ? $kisteScanMap[$nr] : count($kitems);
                    $kistenDetail .= "<li>$label: $scans Scans (" . count($kitems) . " Positionen)</li>";
                }
                $kistenDetail .= '</ul></li>';
            }

            $mail->Body = "
                <p>Wareneingang wurde erfasst.</p>
                <ul>
                    <li><b>Lieferant:</b> $lieferant</li>
                    <li><b>Datum:</b> $datumDE</li>" .
                    ($rolliNr ? "<li><b>Rolli/Karton:</b> $rolliNr</li>" : '') .
                    "<li><b>Scans gesamt:</b> $totalScanCount</li>
                    $kistenDetail
                </ul>
                <p>Das EAN-Scanntableau ist als PDF angehängt.</p>";
            $mail->AltBody = "Wareneingang: $lieferant | $datumDE | $totalScanCount Scans";

            $filename = 'Scanntableau_' . preg_replace('/[^A-Za-z0-9_-]/', '_', $lieferant) . '_' . str_replace('-', '', $lieferdatum) . '.pdf';
            $mail->addStringAttachment($pdfData, $filename, 'base64', 'application/pdf');

            $mail->send();
            echo json_encode(['success' => true, 'message' => 'E-Mail gesendet an ' . $mail_to]);
        } catch (Exception $e) {
            http_response_code(500);
            echo json_encode(['error' => 'E-Mail fehlgeschlagen: ' . $e->getMessage()]);
        }
        break;

    default:
        http_response_code(400);
        echo json_encode(['error' => 'Unknown action: ' . $action]);
        break;
}
