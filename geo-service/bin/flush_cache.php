<?php
declare(strict_types=1);

require_once __DIR__ . '/../src/Bootstrap.php';
\Municipio\Geo\Bootstrap::registrarAutoload();

use Municipio\Geo\Bootstrap;

try {
    $db = Bootstrap::pdoDesdeEntorno();
    $sql = "DELETE FROM geo_cache";
    $st = $db->prepare($sql);
    $st->execute();
    echo "Caché de geocodificación vaciada correctamente (" . $st->rowCount() . " filas eliminadas).\n";
} catch (\Throwable $e) {
    echo "ERROR: " . $e->getMessage() . "\n";
    exit(1);
}
