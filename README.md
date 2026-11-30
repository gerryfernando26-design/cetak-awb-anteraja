# Aplikasi Android: Cetak AWB Anteraja (100mm x 150mm)

Aplikasi Android Native (Kotlin) untuk mencetak label resi Anteraja ukuran **100mm x 150mm** dengan barcode **Code 128** + nomor AWB di bawahnya, langsung terhubung ke **Bluetooth Printer yang sudah paired/terkoneksi di HP**.

## Cara Menjadikan File `.apk`

### Cara 1: Menggunakan Android Studio (Offline di Laptop/MacBook)
1. Ekstrak file ZIP ini.
2. Buka **Android Studio** -> pilih **Open** -> pilih folder `CetakAWBAnteraja`.
3. Tunggu Gradle sinkronisasi selesai.
4. Klik menu atas **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
5. File `.apk` siap diinstall di HP Android (`app/build/outputs/apk/debug/app-debug.apk`).

### Cara 2: Tanpa Install Android Studio (Otomatis via GitHub)
1. Buat repository baru di GitHub.com lalu upload seluruh isi folder ini.
2. Buka tab **Actions** di repository tersebut.
3. Workflow **Build Cetak AWB Anteraja APK** akan berjalan otomatis dan menghasilkan file `CetakAWBAnteraja-APK` (berisi `app-debug.apk`) yang bisa langsung diunduh dan dipasang ke HP.
