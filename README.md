# Vigía: alarma por pérdida de conexión

App Android que suena como alarma de emergencia cuando se cae internet en la casa:
robo de la antena, falla del proveedor o router apagado. **No necesita datos móviles,
servidor ni hardware extra**: cada teléfono vigila por su cuenta.

## Cómo funciona

| Situación | Lo que ve el teléfono | Modo Personal | Modo Estación |
|---|---|---|---|
| Roban la antena / falla el proveedor | Wi-Fi conectado, sin internet | 🔊 Suena | 🔊 Suena |
| Se apaga el router / se va la luz | Desaparece el Wi-Fi | Solo si activas "Sonar también si se pierde el Wi-Fi" | 🔊 Suena |
| Sales de casa | Desaparece el Wi-Fi | No suena | 🔊 Suena (por eso la estación se queda en casa) |

- **Detección:** eventos del sistema (`NetworkCallback`) más un chequeo propio cada 15 s
  (1.1.1.1, 8.8.8.8, google.com y cloudflare.com en paralelo). Con 3 fallos seguidos
  (unos 15–30 s) se declara la caída. Así se ignoran los microcortes.
- **Alarma:** sirena en bucle por el canal de **alarma** (suena con el teléfono en silencio),
  volumen al máximo, vibración y pantalla completa sobre la pantalla de bloqueo.
- **Lo vi:** calla la alarma en este teléfono y avisa a los demás de la casa por el Wi-Fi local
  (UDP broadcast, puerto 47474). Si el router está apagado, cada uno se calla por su cuenta.
- **Posponer** (15 min / 1 h / 8 h): solo en ese teléfono. No existe en modo Estación.
- **Salgo de casa:** desarma el teléfono personal y se vuelve a armar solo al recuperar internet.
- **Historial** de las últimas caídas, guardado en el teléfono.

## Instalar

1. Compila el APK (ver "Compilar") o descárgalo, cópialo al teléfono (cable, Bluetooth, USB…) y ábrelo.
   Android pedirá permitir "instalar apps de origen desconocido".
2. Abre Vigía y deja todo en ✅ en **Permisos y ajustes**:
   - Notificaciones
   - Alarma a pantalla completa (Android 14+)
   - Sin restricción de batería: **imprescindible**, si no Android detiene la vigilancia.
3. En Ajustes → Wi-Fi → tu red, activa *"Mantener conexión aunque no haya internet"*
   si tu teléfono lo ofrece.
4. **Xiaomi, Samsung, Huawei, Oppo, Realme:** activa el "inicio automático" de Vigía
   y ponle la batería en "Sin restricciones". Guía por marca: https://dontkillmyapp.com
5. Pulsa **Probar alarma** para escuchar cómo suena.

**Teléfono estación:** un Android viejo, siempre enchufado en casa, en modo **Estación**,
con el volumen alto o conectado a un parlante. Es la sirena fija de la casa.

## Compilar

Requiere Android Studio (o su JDK 17+ y el Android SDK 36).

```bash
./gradlew assembleDebug
# APK en app/build/outputs/apk/debug/app-debug.apk
```

## Estructura (pensada para crecer)

```
app/src/main/java/app/vigia/
├── Vigia.kt                      # Aquí se arman los módulos (punto único)
├── core/events/SystemEvent.kt    # Contrato de eventos + bus interno
├── core/settings/                # Ajustes e historial (SharedPreferences)
├── connectivity/                 # Módulo: detección de caída de internet
├── alarm/                        # Módulo: reglas, sirena, notificación, pantalla de alarma
├── peers/                        # Módulo: "Lo vi" entre teléfonos por Wi-Fi local
├── service/                      # Servicio 24/7 + arranque al encender el teléfono
└── ui/MainActivity.kt            # Pantalla principal
```

Cada módulo **publica o escucha `SystemEvent`** y no conoce a los demás. Para agregar uno
(por ejemplo, distinguir robo de falla del proveedor haciendo ping a la IP local de la antena):

1. Crea `module/MiModulo.kt` que reciba el `EventBus`.
2. Haz que publique un evento nuevo, por ejemplo `antenna.unreachable` con `Severity.CRITICAL`.
3. Créalo en `Vigia.init()` y agrega la regla en `AlarmCoordinator.handle()`.

Cuando crezca, cada carpeta puede pasar a ser un módulo Gradle sin cambiar el diseño.

## Limitaciones conocidas

- Solo Android 8.0+. iPhone no permite este tipo de vigilancia en segundo plano.
- Solo avisa a teléfonos que estén en casa. Sin datos móviles, no hay forma de avisar afuera.
- Consumo de batería: mantiene la CPU despierta para chequear cada 15 s.
  En la estación (enchufada) no importa; en teléfonos personales, poco pero se nota.
