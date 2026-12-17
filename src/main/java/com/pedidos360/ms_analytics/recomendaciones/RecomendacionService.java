package com.pedidos360.ms_analytics.recomendaciones;

import com.pedidos360.ms_analytics.dynamo.MetricasRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import tools.jackson.databind.json.JsonMapper;

import java.util.*;

@Service
public class RecomendacionService {

    private static final Logger log = LoggerFactory.getLogger(RecomendacionService.class);
    private static final int MAXIMO = 4;

    private final MetricasRepository repo;
    private final KafkaTemplate<String, String> kafka;
    private final JsonMapper jsonMapper;
    private final RestClient productosClient;
    private final String topico;

    public RecomendacionService(MetricasRepository repo,
                                KafkaTemplate<String, String> kafka,
                                JsonMapper jsonMapper,
                                @Value("${productos.api.url}") String productosUrl,
                                @Value("${analytics.topico-recomendaciones}") String topico) {
        this.repo = repo;
        this.kafka = kafka;
        this.jsonMapper = jsonMapper;
        this.productosClient = RestClient.create(productosUrl);
        this.topico = topico;
    }

    // Reglas, en este orden de prioridad:
    //  1) Otros productos de la MISMA CATEGORIA del producto que se esta viendo
    //  2) Productos que el usuario aun no ha visto, de sus categorias favoritas
    //     (puntaje por categoria = vistas + 3 * agregados al carrito)
    //  3) Los mas populares de toda la tienda (para completar)
    public List<ProductoDto> recomendarPara(String usuarioId, Long productoActualId) {

        List<ProductoDto> catalogo = obtenerCatalogo();

        // Popularidad global: vistas + 3 * agregados por producto
        Map<Long, Double> popularidad = new HashMap<>();
        for (Map<String, AttributeValue> fila : repo.totalesPorProducto()) {
            popularidad.put(numeroL(fila, "productoId"), puntaje(fila));
        }

        // Producto que el usuario esta viendo ahora (si lo informa el frontend)
        ProductoDto actual = null;
        if (productoActualId != null) {
            for (ProductoDto p : catalogo) {
                if (productoActualId.equals(p.id())) {
                    actual = p;
                    break;
                }
            }
        }

        // Historial del usuario: puntaje por categoria y productos que ya vio
        Map<String, Double> porCategoria = new HashMap<>();
        Set<Long> vistos = new HashSet<>();
        if (usuarioId != null && !usuarioId.isBlank()) {
            for (Map<String, AttributeValue> fila : repo.interaccionesDeUsuario(usuarioId)) {
                vistos.add(numeroL(fila, "productoId"));
                AttributeValue cat = fila.get("categoria");
                if (cat != null && cat.s() != null) {
                    porCategoria.merge(cat.s(), puntaje(fila), Double::sum);
                }
            }
        }

        List<ProductoDto> resultado = new ArrayList<>();
        Set<Long> incluidos = new HashSet<>();
        if (actual != null) {
            incluidos.add(actual.id());
        }

        // 1) Misma categoria que el producto actual (primero los no vistos, luego los mas populares)
        if (actual != null && actual.categoria() != null) {
            final String categoriaActual = actual.categoria();
            final Set<Long> vistosFinal = vistos;
            catalogo.stream()
                    .filter(p -> categoriaActual.equals(p.categoria()))
                    .filter(p -> !incluidos.contains(p.id()))
                    .sorted(Comparator
                            .comparingInt((ProductoDto p) -> vistosFinal.contains(p.id()) ? 1 : 0)
                            .thenComparing(p -> -popularidad.getOrDefault(p.id(), 0.0)))
                    .limit(MAXIMO)
                    .forEach(p -> {
                        resultado.add(p);
                        incluidos.add(p.id());
                    });
        }

        // 2) Categorias favoritas del usuario, productos que aun no ha visto
        if (resultado.size() < MAXIMO) {
            final Set<Long> vistosFinal = vistos;
            catalogo.stream()
                    .filter(p -> !incluidos.contains(p.id()))
                    .filter(p -> !vistosFinal.contains(p.id()))
                    .filter(p -> porCategoria.containsKey(p.categoria()))
                    .sorted(Comparator
                            .comparingDouble((ProductoDto p) -> porCategoria.get(p.categoria())).reversed()
                            .thenComparing(p -> -popularidad.getOrDefault(p.id(), 0.0)))
                    .limit(MAXIMO - resultado.size())
                    .forEach(p -> {
                        resultado.add(p);
                        incluidos.add(p.id());
                    });
        }

        // 3) Si aun faltan, los mas populares de la tienda
        if (resultado.size() < MAXIMO) {
            catalogo.stream()
                    .filter(p -> !incluidos.contains(p.id()))
                    .sorted(Comparator.comparingDouble(
                            (ProductoDto p) -> popularidad.getOrDefault(p.id(), 0.0)).reversed())
                    .limit(MAXIMO - resultado.size())
                    .forEach(p -> {
                        resultado.add(p);
                        incluidos.add(p.id());
                    });
        }

        publicar(usuarioId, resultado);
        return resultado;
    }

    private List<ProductoDto> obtenerCatalogo() {
        ProductoDto[] lista = productosClient.get()
                .uri("/api/productos")
                .retrieve()
                .body(ProductoDto[].class);
        return lista == null ? List.of() : List.of(lista);
    }

    // Publica el resultado en tienda.recomendaciones (si Kafka falla, no se cae la API)
    private void publicar(String usuarioId, List<ProductoDto> recomendados) {
        try {
            String json = jsonMapper.writeValueAsString(Map.of(
                    "usuarioId", usuarioId == null ? "anonimo" : usuarioId,
                    "productoIds", recomendados.stream().map(ProductoDto::id).toList(),
                    "fecha", java.time.Instant.now().toString()));
            kafka.send(topico, usuarioId == null ? "anonimo" : usuarioId, json);
        } catch (Exception e) {
            log.warn("No se pudo publicar en {}: {}", topico, e.getMessage());
        }
    }

    private static double puntaje(Map<String, AttributeValue> fila) {
        return numeroD(fila, "vistas") + 3 * numeroD(fila, "agregados");
    }

    private static double numeroD(Map<String, AttributeValue> fila, String clave) {
        AttributeValue v = fila.get(clave);
        return (v == null || v.n() == null) ? 0 : Double.parseDouble(v.n());
    }

    private static Long numeroL(Map<String, AttributeValue> fila, String clave) {
        return Long.parseLong(fila.get(clave).n());
    }
}