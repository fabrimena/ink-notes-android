# Flujo de trabajo

## Ramas

```
main      ●────────────────────────────────●──────────►   versiones publicadas (tags vX.Y.Z)
           \                              /
develop     ●───●───────●───────●───────●───────────►   integración
                 \     / \     / \     /
feat/…            ●───●   ●───●   ●───●                   una rama por cambio
```

| Rama | Uso |
|:---|:---|
| `main` | Solo recibe merges de `develop` cuando hay una versión lista. Cada merge lleva un tag. |
| `develop` | Rama de integración. La CI debe estar en verde antes de pasar a `main`. |
| `feat/<tema>` | Funcionalidades nuevas. |
| `fix/<tema>` | Correcciones. |
| `docs/<tema>` | Solo documentación. |
| `release/<versión>` | Preparar una versión: subir `versionCode`/`versionName` y cerrar el changelog. |

Las ramas se integran con `--no-ff` para que el historial muestre qué commits pertenecen a cada cambio.

## Commits

Formato: `tipo: descripción en minúscula que termina en punto.`

| Tipo | Uso |
|:---|:---|
| `new` | Algo que no existía: archivos, pantallas, workflows |
| `edit` | Cambios a algo que ya existía, sin corregir un error |
| `fix` | Corrección de un error |

Ejemplo: `fix: el borrador ya no salta trazos finos al moverse rapido.`

## Integración continua

`.github/workflows/ci.yml` corre en cada push o pull request a `main` y `develop`:

1. Valida el Gradle wrapper.
2. `lintDebug`
3. `testDebugUnitTest`
4. `assembleDebug`, y sube el APK de debug y los reportes como artefactos (14 días).

## Publicar una versión

1. Desde `develop`, crea la rama `release/<versión>`. Ahí sube `versionCode` (+1) y `versionName` en
   `app/build.gradle.kts`, y mueve lo de *Sin publicar* a una sección nueva en `CHANGELOG.md`.
2. Integra la rama en `develop` y espera la CI en verde.
3. Integra `develop` en `main` (`git merge --no-ff develop`) y sube `main`.
4. Publica el release en GitHub con un tag nuevo igual a la versión, por ejemplo `v1.0.0`, apuntando a
   `main`. Se puede hacer desde *Releases → Draft a new release* (también desde el celular) o con
   `gh release create v1.0.0 --target main --title v1.0.0 --notes ""`.
5. `.github/workflows/release.yml` se ejecuta al publicarse el release. Verifica que el tag coincida
   con `versionName`, corre las pruebas, compila el APK firmado, comprueba que no quedó firmado con la
   llave de debug y lo adjunta al release con su SHA-256. La descripción del release se reemplaza por
   la sección correspondiente del changelog.

## Firma del APK

Android solo instala una actualización si está firmada con la misma llave que la versión instalada.
Por eso todas las versiones se firman con una única llave de release.

La llave está en el repositorio, pero cifrada: `signing/release.jks.enc` es el keystore PKCS12
cifrado con AES-256 y una clave derivada con PBKDF2 (200 000 iteraciones). Sin la contraseña es
inservible. La contraseña vive solo en el secreto `SIGNING_PASSWORD` del repositorio
(*Settings → Secrets and variables → Actions*) y cumple dos funciones:

1. Descifra `release.jks.enc` en el runner, en un directorio temporal que se descarta al terminar.
2. Es la contraseña del keystore y de la llave (alias `inknotes`).

Al pegar el secreto en GitHub hay que evitar espacios o saltos de línea al final: cambiarían la
contraseña y el descifrado fallaría.

Para compilar un release firmado en local:

```bash
openssl enc -d -aes-256-cbc -pbkdf2 -iter 200000 \
  -in signing/release.jks.enc -out /tmp/release.jks -pass env:SIGNING_PASSWORD

export SIGNING_KEYSTORE_PATH=/tmp/release.jks
export SIGNING_STORE_PASSWORD="$SIGNING_PASSWORD" SIGNING_KEY_PASSWORD="$SIGNING_PASSWORD"
export SIGNING_KEY_ALIAS=inknotes
./gradlew assembleRelease
```

Sin esas variables, `assembleRelease` firma con la llave de debug. Los `.jks` sin cifrar están en
`.gitignore` para que nunca se suban por accidente.

> Si se pierde la contraseña no se pueden publicar actualizaciones compatibles: habría que desinstalar
> la app (y perder las notas) para instalar una versión firmada con una llave nueva. Guarda una copia de
> la contraseña y del keystore en un lugar seguro.
