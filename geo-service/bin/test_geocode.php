<?php
declare(strict_types=1);

require_once __DIR__ . '/../src/Bootstrap.php';
\Municipio\Geo\Bootstrap::registrarAutoload();

use Municipio\Geo\Bootstrap;

$query = 'C 43 - DEAN FUNES 27';
echo "Probando geocodificación para: '$query'\n";

try {
    $geo = Bootstrap::servicio();
    $res = $geo->geocodificar($query, 'local');
    echo json_encode($res, JSON_PRETTY_PRINT | JSON_UNESCAPED_UNICODE) . "\n";
} catch (\Throwable $e) {
    echo "ERROR: " . $e->getMessage() . "\n";
    exit(1);
}
