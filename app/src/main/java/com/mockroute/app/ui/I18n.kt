package com.mockroute.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * English ↔ Spanish for the app's fixed labels. English text is the key: [tr] returns the Spanish text when the
 * app language is Spanish and the label is in the dictionary; anything else (including labels with numbers in
 * them) stays in English. Notification, tile and shortcut texts use Android string resources (values-es).
 */
object I18n {
    var spanish by mutableStateOf(false)
        private set

    /** [language]: "system", "en" or "es". */
    fun apply(language: String) {
        spanish = when (language) {
            "es" -> true
            "en" -> false
            else -> Locale.getDefault().language == "es"
        }
    }

    fun tr(en: String): String = if (spanish) ES[en] ?: en else en

    private val ES: Map<String, String> = mapOf(
        // Toolbar and map
        "Map" to "Mapa", "Route" to "Ruta", "Trace" to "Trazar", "Draw" to "Dibujar", "Area" to "Zona",
        "Be here" to "Estar aquí", "Walk here" to "Caminar aquí", "Selected point" to "Punto elegido", "Close" to "Cerrar",
        "Pause" to "Pausa", "Resume" to "Seguir", "Stop" to "Parar", "Skip" to "Siguiente", "OK" to "Vale",
        "Hide" to "Ocultar", "Open" to "Abrir", "Done" to "Listo", "Cancel" to "Cancelar", "Save" to "Guardar",
        "Start" to "Empezar", "Retry" to "Reintentar", "Later" to "Luego", "Delete" to "Borrar", "Edit" to "Editar",
        "Back" to "Atrás", "Automatic" to "Automático", "Remove" to "Quitar", "+ Add" to "+ Añadir",
        // Route sheet
        "Walk" to "A pie", "Car" to "Coche", "Bus" to "Autobús",
        "Undo" to "Deshacer", "Clear" to "Borrar todo", "Start at my location" to "Empezar en mi ubicación",
        "Move A" to "Mover A",
        "A = my location" to "A = mi ubicación", "Clear B" to "Quitar B", "Speed & time" to "Velocidad y tiempo",
        "Shuffle" to "Variar", "Shuffle all" to "Variar todo", "Keep duration" to "Mantener duración",
        "Generating plan…" to "Preparando…", "Generating…" to "Preparando…", "Fix speed & time to get a plan." to "Ajusta velocidad y tiempo para poder empezar.",
        "Re-fetch" to "Actualizar", "Traffic: TomTom (historic)" to "Tráfico: TomTom (histórico)",
        // Speed & time screen
        "Speed" to "Velocidad", "Time" to "Tiempo", "Feasible ✓" to "Posible ✓", "Not feasible" to "No es posible",
        "Top acceleration" to "Aceleración máxima", "Top speed" to "Velocidad máxima", "Longest time" to "Tiempo máximo", "Slider scale:" to "Escala:", "Mean" to "Media", "Mode" to "Moda",
        "Your own values." to "Tus propios valores.",
        "Your own values for this route. A different route starts with automatic values again." to
            "Tus propios valores para esta ruta. Otra ruta empezará de nuevo con valores automáticos.",
        "Automatic, from traffic (TomTom historic). Change anything you like." to "Automático, según el tráfico (histórico de TomTom). Cambia lo que quieras.",
        "Automatic, the route provider's own time. Change anything you like." to "Automático: el tiempo que da el proveedor de rutas. Cambia lo que quieras.",
        "Automatic, the usual speed at this hour (the route has no time of its own). Change anything you like." to
            "Automático: la velocidad habitual a esta hora (la ruta no trae un tiempo propio). Cambia lo que quieras.",
        "That time isn't possible within the limits (100 km/h, 6 h, the acceleration), so this route takes another one." to
            "Ese tiempo no es posible dentro de los límites (100 km/h, 6 h, la aceleración), así que esta ruta tarda otro.",
        "Standard values. Change anything you like." to "Valores estándar. Cambia lo que quieras.",
        "Reset to standard values" to "Volver a los valores estándar",
        "Fix it (lowering one raises the other):" to "Arréglalo (bajar uno sube el otro):",
        // Area
        "Building" to "Edificio", "Streets" to "Calles", "Shape" to "Forma", "Start point" to "Inicio", "End point" to "Final",
        "Favourite spots" to "Sitios favoritos", "Close shape" to "Cerrar forma", "Reopen" to "Reabrir",
        "How you move around" to "Cómo te mueves", "Natural sway" to "Vaivén natural", "Go spot to spot" to "De sitio en sitio",
        "Stroll around" to "Pasear", "Drift around" to "Deambular", "3D preview" to "Vista 3D", "Update streets" to "Actualizar calles",
        "Height" to "Altura", "Auto-rotate" to "Girar solo", "Where you'll wander (3D)" to "Por dónde te moverás (3D)",
        "Draw the area" to "Dibuja la zona", "Close the shape" to "Cierra la forma", "Loading the streets…" to "Cargando las calles…",
        "Tap the map to add the area's corners" to "Toca el mapa para añadir las esquinas de la zona",
        "Finish the area first (its shape, start and end points)" to "Termina antes la zona (forma, inicio y final)",
        // Trip
        "Your real location (captured before mocking)" to "Tu ubicación real (tomada antes de simular)", "Custom point" to "Punto elegido",
        "Your real location when this trip was made (you're somewhere else now)" to "Tu ubicación real cuando hiciste este viaje (ahora estás en otro sitio)",
        "Start point A" to "Punto de inicio A", "Use my location" to "Usar mi ubicación", "Move on map" to "Mover en el mapa",
        "+ Route" to "+ Ruta", "+ Building" to "+ Edificio", "+ Streets" to "+ Calles", "+ Pause" to "+ Pausa",
        "+ Route at start" to "+ Ruta al inicio", "+ Pause at start" to "+ Pausa al inicio",
        "Prepare trip" to "Preparar viaje", "Start trip" to "Empezar viaje", "Show on map" to "Ver en el mapa",
        "Start from here" to "Empezar desde aquí", "Reset to automatic" to "Volver a automático",
        "Files" to "Archivos", "Save as…" to "Guardar como…", "New" to "Nuevo", "Export JSON" to "Exportar JSON",
        "Import" to "Importar", "Export GPX" to "Exportar GPX", "Saved trips" to "Viajes guardados",
        "Snap to edge" to "Ajustar al borde", "Add connector route" to "Añadir ruta de enlace",
        "No steps yet. Add a route, a building, some streets or a pause below." to "Aún no hay pasos. Añade abajo una ruta, un edificio, unas calles o una pausa.",
        "Changed since it was prepared. “Start trip” prepares it again by itself." to "Ha cambiado desde que se preparó. «Empezar viaje» lo prepara otra vez solo.",
        "step" to "paso", "steps" to "pasos", "Preparing step" to "Preparando el paso", "Editing step" to "Editando el paso",
        "drag the first or last point to move it" to "arrastra el primer o el último punto para moverlo",
        "Replace the current trip?" to "¿Reemplazar el viaje actual?", "Replace" to "Reemplazar",
        "its latest changes aren't saved and will be lost. Use “Save as…” first to keep them." to
            "sus últimos cambios no están guardados y se perderán. Usa antes «Guardar como…» para conservarlos.",
        "Save trip" to "Guardar viaje", "Name" to "Nombre", "Replace the saved trip?" to "¿Reemplazar el viaje guardado?",
        "is already saved. Replace it with the current trip?" to "ya está guardado. ¿Reemplazarlo por el viaje actual?",
        "Delete the saved trip?" to "¿Borrar el viaje guardado?", "Preparing the trip…" to "Preparando el viaje…",
        "Prepare the trip first" to "Prepara antes el viaje", "Can't read that file" to "No se puede leer ese archivo",
        "Add at least one step to the trip first" to "Añade antes al menos un paso al viaje",
        "not prepared yet" to "sin preparar", "changed since it was prepared" to "ha cambiado desde que se preparó",
        "Draw and close this area's shape (Edit)." to "Dibuja y cierra la forma de esta zona (Editar).",
        "Real location unknown — tap the location button on the map first" to "Ubicación real desconocida: toca antes el botón de ubicación en el mapa",
        "A is fixed: the first step is a pause at that point. Delete the steps to change it." to
            "A está fijo: el primer paso es una pausa en ese punto. Borra los pasos para cambiarlo.",
        "Start and end are fixed by the neighbouring steps" to "El inicio y el final están fijados por los pasos vecinos",
        "The start is fixed by the neighbouring step" to "El inicio está fijado por el paso vecino",
        "The end is fixed by the neighbouring step" to "El final está fijado por el paso vecino",
        // Feedback and what can't be done
        "Trip" to "Viaje", "Set up" to "Configurar", "Continue" to "Continuar", "Discard" to "Descartar", "Keep editing" to "Seguir editando",
        "Discard the changes to this step?" to "¿Descartar los cambios de este paso?", "Next step" to "Siguiente paso", "Paused" to "En pausa",
        "What you changed since you opened it will be lost." to "Se perderá lo que has cambiado desde que lo abriste.",
        "The phone isn't set up yet: nothing can start." to "Falta configurar el móvil: todavía no se puede empezar nada.",
        "Starting: reading your real location first…" to "Empezando: primero leo tu ubicación real…",
        "Tap the map to be somewhere, or choose Route, Trace, Draw or Area above." to "Toca el mapa para estar en un sitio, o elige arriba Ruta, Trazar, Dibujar o Zona.",
        "Tap the map to set the start" to "Toca el mapa para poner el inicio", "Tap the map to set where to go" to "Toca el mapa para poner a dónde ir",
        "Tap the map to set where this step ends" to "Toca el mapa para poner dónde acaba este paso",
        "Tap the map to set where this step starts" to "Toca el mapa para poner dónde empieza este paso",
        "Tap the map to add points" to "Toca el mapa para añadir puntos", "Draw the shape and close it" to "Dibuja la forma y ciérrala",
        "Tap the map street by street" to "Toca el mapa calle a calle", "Tap points to draw freely" to "Toca puntos para dibujar libremente",
        "Tap the next point" to "Toca el siguiente punto", "Tap map for A…" to "Toca el mapa para A…", "Plan" to "Plan",
        "You stay here until you tap Stop." to "Te quedas aquí hasta que toques Parar.", "Arrived" to "Has llegado", "left" to "restantes",
        "Holding position" to "Quieto en un punto", "Walking straight" to "Caminando en línea recta", "Following route" to "Siguiendo la ruta",
        "Following plan" to "Siguiendo la ruta", "Wandering" to "Paseando por la zona",
        "away" to "de distancia", "walk" to "a pie", "too far to walk" to "demasiado lejos para ir a pie",
        "Points cleared" to "Puntos borrados", "Shape cleared" to "Forma borrada", "Step deleted" to "Paso borrado",
        "Can't undo: the trip has changed since" to "No se puede deshacer: el viaje ha cambiado después",
        "Trip stopped at" to "Viaje parado al", "Stop the current simulation first" to "Para antes la simulación actual",
        "The shape is closed. Drag a corner to change it, or tap Reopen to add more." to "La forma está cerrada. Arrastra una esquina para cambiarla o toca Reabrir para añadir más.",
        "Running now. Stop it to change the trip." to "En marcha. Páralo para cambiar el viaje.", "Add a step to start" to "Añade un paso para empezar",
        "Finish step" to "Terminar el paso", "Not known yet: tap Use my location." to "Aún no se conoce: toca Usar mi ubicación.",
        "Details ▾" to "Detalles ▾", "Details ▴" to "Detalles ▴", "slow spot(s) marked on the map" to "punto(s) lento(s) marcados en el mapa",
        "No notable congestion" to "Sin atascos destacables",
        "More ▾" to "Más ▾", "Less ▴" to "Menos ▴", "Ready: everything needed is done." to "Listo: está todo lo necesario.",
        "Do the ones marked “!”, from top to bottom. Each one turns green by itself when you come back." to
            "Haz los marcados con «!», de arriba abajo. Cada uno se pone verde solo cuando vuelves.",
        // Settings
        "Settings" to "Ajustes", "Check setup" to "Revisar configuración", "GPS noise" to "Ruido GPS", "Routing" to "Rutas",
        "Traffic (Car/Bus)" to "Tráfico (coche/autobús)", "Last real location" to "Última ubicación real", "About" to "Acerca de",
        "Debug overlay" to "Capa de depuración", "Test routing" to "Probar rutas", "Language" to "Idioma", "Units" to "Unidades",
        "Map style" to "Estilo del mapa", "Dark" to "Oscuro", "Light" to "Claro", "System" to "Sistema",
        "Metric (km/h, m)" to "Métrico (km/h, m)", "Imperial (mph, ft)" to "Imperial (mph, ft)",
        "Starting…" to "Empezando…", "Running… lock the screen or switch apps for 10 minutes." to "En marcha… bloquea la pantalla o cambia de app durante 10 minutos.",
        "The test couldn't start." to "La prueba no pudo empezar.",
        "Background test" to "Prueba en segundo plano", "Run 10-minute test" to "Probar 10 minutos",
        "Xiaomi / HyperOS helper" to "Ayuda Xiaomi / HyperOS", "Open Autostart" to "Abrir Inicio automático", "Open app info" to "Abrir info de la app",
        "Realistic: the dot drifts slowly and stays within a metre of the true path, as Google Maps shows a real phone. Light: half of that. Heavy: a bad signal, with errors of several metres, jumps and gaps. Applies from the next Start." to
            "Realista: el punto se mueve despacio y no se aleja más de un metro del camino real, como muestra Google Maps un móvil de verdad. Suave: la mitad. Fuerte: mala señal, con errores de varios metros, saltos y cortes. Se aplica en el próximo inicio.",
        "Off" to "Desactivado", "Light noise" to "Suave", "Realistic" to "Realista", "Heavy" to "Fuerte",
        "Google Play services mock layer" to "Capa de Google Play services",
        // Wizard / onboarding
        "Set up MockRoute" to "Configurar MockRoute", "Skip for now" to "Saltar por ahora", "Continue to map" to "Ir al mapa",
        "All set — open the map" to "Todo listo: abrir el mapa", "I understand" to "Entendido", "Before you simulate" to "Antes de simular",
        "Next" to "Siguiente", "Get started" to "Empezar",
        "Pretend to be somewhere else" to "Finge estar en otro sitio",
        "MockRoute makes your phone report a location you choose: a point, a route along real streets, a walk inside a building or around a neighbourhood." to
            "MockRoute hace que el móvil informe de la ubicación que tú elijas: un punto, una ruta por calles reales, un paseo dentro de un edificio o por un barrio.",
        "It moves like a person" to "Se mueve como una persona",
        "Speeds change along the way and with traffic, walkers wait at crossings during trips, and the position drifts slightly, as on a real phone." to
            "La velocidad cambia por el camino y con el tráfico, en los viajes los peatones esperan en los cruces y la posición se mueve un poco, como en un móvil real.",
        "Chain a whole day" to "Encadena todo un día",
        "Build a trip from steps (route, building, streets, pause). Each step starts where the last one ended. Other apps can detect mock locations: use it for testing and privacy only." to
            "Crea un viaje por pasos (ruta, edificio, calles, pausa). Cada paso empieza donde acabó el anterior. Otras apps pueden detectar ubicaciones simuladas: úsalo solo para pruebas y privacidad.",
        "Offline: showing saved map and routes only" to "Sin conexión: solo mapa y rutas guardados",
        "was interrupted at" to "se interrumpió al",
        "Resume trip" to "Continuar viaje", "Dismiss" to "Descartar",
    )
}
