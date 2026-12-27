# Teclado Bluetooth para Android

Convierte un celular Android en teclado y touchpad Bluetooth de una tablet (u otro
equipo que acepte teclados Bluetooth). La tablet no necesita instalar nada.

Requiere Android 9 o superior en el celular, y que su fabricante no haya desactivado
el perfil HID de Bluetooth.

## Instalar

1. En GitHub, abre **Actions**, la última ejecución correcta de **APK**, y descarga
   `teclado-bluetooth-apk` (hay que iniciar sesión).
2. Descomprime el ZIP en el celular y abre `app-debug.apk`. Android pedirá permiso
   para instalar apps de esa fuente.

Con el secreto `SIGNING_KEY` (almacén PKCS12 en base64) todas las compilaciones llevan la
misma firma y se instalan encima de la anterior. Sin él, cada una lleva una clave distinta
y hay que desinstalar antes la versión previa.

## Conectar

1. Si los dispositivos ya estaban emparejados, olvida el emparejamiento en ambos.
2. Abre la app en el celular, da el permiso y pulsa **Hacer visible**.
3. En la tablet, abre Ajustes → Bluetooth y elige el celular.
4. En los ajustes de teclado físico de la tablet, elige la misma distribución que en la
   app (por defecto, español de Latinoamérica). Si no coincide, saldrán otros símbolos
   (por ejemplo, `;` en lugar de `ñ` si la tablet está en inglés).

La app debe estar abierta en pantalla: Android corta la conexión en segundo plano. Al volver a
abrirla se reconecta con el último equipo, salvo que hayas pulsado **Desconectar**.

## Uso

- Mantén pulsada una vocal para escribirla con acento. La ü está en `?#`.
- **Mi teclado** cambia al teclado habitual del celular (Gboard, etc.), con dictado,
  deslizamiento y autocorrección. Los emojis no se pueden enviar por Bluetooth HID.
- Shift, Ctrl y Alt se aplican a la siguiente tecla: `Ctrl` y luego `c` copia.
- Touchpad: un dedo mueve, un toque hace clic, dos dedos desplazan y un toque con dos
  dedos hace clic derecho. Para arrastrar, mantén **Izquierdo** y mueve con otro dedo.

- Velocidad del cursor, vibración, distribución y guía inicial: botón **Ajustes**.

## Compilar

`./gradlew testDebugUnitTest assembleDebug` (JDK 17 y SDK de Android).
