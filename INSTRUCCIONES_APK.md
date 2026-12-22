# 🚀 Instrucciones para generar el APK de Producción de Fluxo

## Opción A: Desde Android Studio (Recomendado y más sencillo)
1. Ve al menú superior: **Build** > **Generate Signed Bundle / APK...**
2. Selecciona **APK** y haz clic en **Next**.
3. Si no tienes un Keystore, haz clic en **Create new...**:
   - Key store path: `C:\Fluxo\fluxo_release.jks`
   - Password: (elige una contraseña segura y anótala, ej: Fluxo2026!)
   - Confirm: (la misma contraseña)
   - Alias: `fluxo_key`
   - Validity (years): 25
   - First and Last Name: Plutarco Pérez Flores
   - Organization: PPF
   - Haz clic en **OK**.
4. Haz clic en **Next**.
5. Selecciona **release** como Build Variant.
6. Marca las casillas de firma:
   - [x] V1 (Jar Signature)
   - [x] V2 (Full APK Signature)
7. Haz clic en **Finish**.
8. Android Studio compilará el APK optimizado con R8. Al terminar, aparecerá una notificación "APK(s) generated successfully". Haz clic en **locate** para abrir la carpeta y encontrar el archivo `app-release.apk`.

## 📱 Instalación en tu teléfono
1. Conecta tu teléfono al PC con el cable USB.
2. Copia el archivo `app-release.apk` a una carpeta de tu teléfono (ej: `Descargas`).
3. En tu teléfono, abre el administrador de archivos, ve a `Descargas` y toca el archivo `app-release.apk`.
4. Si te lo pide, permite la instalación de "Orígenes desconocidos" para tu administrador de archivos.
5. ¡Listo! Fluxo está instalado como una app de producción oficial, sin modo depuración.
