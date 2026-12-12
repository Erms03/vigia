# Vigía: alarma por pérdida de conexión

App Android que suena como alarma de emergencia cuando se cae internet en la casa:
robo de la antena, falla del proveedor o router apagado. **No necesita datos móviles,
servidor ni hardware extra**: cada teléfono vigila por su cuenta.

Hecha con **Expo (SDK 58) + React Native** para la interfaz y un **módulo nativo local en Kotlin**
para todo lo que tiene que correr en segundo plano (detección, sirena, servicio 24/7).
Los builds se hacen en la nube con **EAS Build**.

## Cómo funciona

| Situación | Lo que ve el teléfono | Modo Personal | Modo Estación |
|---|---|---|---|
| Roban la antena / falla el proveedor | Wi-Fi conectado, sin internet | 🔊 Suena | 🔊 Suena |
| Se apaga el router / se va la luz | Desaparece el Wi-Fi | Solo si activas "Sonar también si se pierde el Wi-Fi" | 🔊 Suena |
| Sales de casa | Desaparece el Wi-Fi | No suena | 🔊 Suena (por eso la estación se queda en casa) |

- **Detección:** eventos del sistema (`NetworkCallback`) más un chequeo propio en bucle contra
  varias IPs públicas a la vez (1.1.1.1, 8.8.8.8, 9.9.9.9, 208.67.222.222; puertos 53 y 443).
  Sin DNS, para que nada se quede colgado, y gana el primero que responde.
- **Sensibilidad** (por teléfono):

  | Sensibilidad | Chequeo | Fallos para sonar | Suena como máximo en |
  |---|---|---|---|
  | Rápida (por defecto) | cada 2 s | 2 | ~6 s |
  | Normal | cada 4 s | 3 | ~13 s |
  | Tolerante | cada 8 s | 5 | ~35 s |

  Más rápida = más riesgo de falsa alarma si el proveedor tiene microcortes.
- **Alarma:** sirena en bucle por el canal de **alarma** (suena con el teléfono en silencio),
  volumen al máximo, vibración y pantalla completa sobre la pantalla de bloqueo.
- **Lo vi:** calla la alarma en este teléfono y avisa a los demás de la casa por el Wi-Fi local
  (UDP broadcast, puerto 47474). Si el router está apagado, cada uno se calla por su cuenta.
- **Posponer** (15 min / 1 h / 8 h): solo en ese teléfono. No existe en modo Estación.
- **Salgo de casa:** desarma el teléfono personal y se vuelve a armar solo al recuperar internet.
- **Historial** de las últimas caídas, guardado en el teléfono.

## Instalar el preview

1. Abre el enlace del build en [expo.dev](https://expo.dev) (o escanea su código QR) desde el teléfono
   y pulsa **Install**. Android pedirá permitir "instalar apps de origen desconocido".
2. Abre Vigía y deja todo en ✅ en **Permisos y ajustes**:
   - Notificaciones
   - Alarma a pantalla completa (Android 14+)
   - Sin restricción de batería: **imprescindible**, si no Android detiene la vigilancia.
3. En Ajustes → Wi-Fi → tu red, activa *"Mantener conexión aunque no haya internet"*
   si tu teléfono lo ofrece.
4. **Xiaomi, Samsung, Huawei, Oppo, Realme:** activa el "inicio automático" de Vigía
   y ponle la batería en "Sin restricciones". Guía por marca: https://dontkillmyapp.com
5. Elige la **sensibilidad**. Para la estación, Rápida.

**Teléfono estación:** un Android viejo, siempre enchufado en casa, en modo **Estación**,
con el volumen alto o conectado a un parlante. Es la sirena fija de la casa.

## Desarrollo

Requisitos: Node 22+ y, para compilar en local, Android Studio.

```bash
npm install
npm run typecheck
```

**Build de preview en la nube (APK instalable):**

```bash
npm run build:preview
```

**Compilar y abrir en un emulador o teléfono conectado:**

```bash
npm run android
```

Las carpetas `android/` e `ios/` **no se versionan**: Expo las genera con `npx expo prebuild`
a partir de `app.json` (Continuous Native Generation). Los permisos, el servicio y la pantalla
de alarma vienen del manifiesto del módulo nativo.

### Perfiles de EAS (`eas.json`)

| Perfil | Resultado | Uso |
|---|---|---|
| `preview` | APK, distribución interna | Instalar directo en los teléfonos de la casa |
| `production` | AAB | Google Play, si algún día se publica |

## Estructura

```
App.tsx                        # Pantalla principal (React Native)
src/
├── useVigia.ts                # Estado del motor nativo, por eventos
└── format.ts                  # Textos y formatos de fecha
modules/vigia-core/            # Módulo nativo local (Expo Modules API)
├── src/                       # API de TypeScript y tipos
└── android/src/main/
    ├── AndroidManifest.xml    # Permisos, servicio, receptores y pantalla de alarma
    ├── res/raw/sirena.wav
    └── java/app/vigia/engine/
        ├── VigiaCoreModule.kt # Puente Kotlin ↔ JavaScript
        ├── Vigia.kt           # Aquí se arman los módulos del motor
        ├── core/events/       # Contrato de eventos + bus interno
        ├── core/settings/     # Ajustes e historial
        ├── connectivity/      # Detección de caída de internet
        ├── alarm/             # Reglas, sirena, notificación, pantalla de alarma (nativa)
        ├── peers/             # "Lo vi" entre teléfonos por Wi-Fi local
        └── service/           # Servicio 24/7 + arranque al encender el teléfono
```

La lógica crítica vive en Kotlin para que siga funcionando con la app cerrada; React Native
solo muestra el estado y envía acciones. Cada módulo del motor **publica o escucha
`SystemEvent`** y no conoce a los demás. Para agregar uno (por ejemplo, distinguir robo de
falla del proveedor haciendo ping a la IP local de la antena):

1. Crea el módulo en `modules/vigia-core/android/.../engine/` y que reciba el `EventBus`.
2. Haz que publique un evento nuevo, por ejemplo `antenna.unreachable` con `Severity.CRITICAL`.
3. Créalo en `Vigia.ensureInit()` y agrega la regla en `AlarmCoordinator.handle()`.
4. Si la interfaz necesita mostrarlo, agrégalo a `snapshot()` en `VigiaCoreModule.kt`
   y a los tipos en `modules/vigia-core/src/VigiaCore.types.ts`.

## Limitaciones conocidas

- Solo Android 8.0+. iPhone no permite este tipo de vigilancia en segundo plano.
- Solo avisa a teléfonos que estén en casa. Sin datos móviles, no hay forma de avisar afuera.
- Consumo de batería: mantiene la CPU despierta para chequear cada 15 s.
  En la estación (enchufada) no importa; en teléfonos personales, poco pero se nota.
