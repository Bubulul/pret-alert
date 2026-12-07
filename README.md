# Preț Alert

Aplicație Android care urmărește prețurile produselor din magazinele online din România. Te anunță când un preț scade și îți spune dacă site-ul pare sigur pentru cumpărături.

## Ce face

- **Adaugi un produs** din browser sau din aplicația magazinului: apeși *Distribuie* și alegi *Urmărește prețul*. Poți și să lipești linkul în aplicație, cu butonul ＋.
- **Verifică singură prețurile în fundal**, implicit la 4 ore (poți alege între 1 oră și o dată pe zi), și îți trimite **notificare** la orice scădere sau când produsul ajunge la prețul dorit.
- **Verifică siguranța site-ului**: HTTPS, vechimea domeniului, CUI și Reg. Com., trimiterea la ANPC și SOL, politica de retur, plata ramburs, nume care imită magazine cunoscute. Rezultatul e 🟢 / 🟡 / 🔴, cu motivele afișate.
- **Istoric de preț**, cel mai mic preț văzut și compararea rapidă pe Compari.ro.
- Totul rămâne pe telefon: nu ai nevoie de cont și nu există server.

## Magazine testate ca format
Prețul se citește din datele structurate (schema.org), pe care le au majoritatea magazinelor mari: eMAG, Altex, Flanco, Cel.ro, PC Garage, evoMAG etc. Pentru eMAG există și o regulă separată. Dacă un site blochează verificările automate, aplicația afișează eroarea lângă produs.

## Cum obții APK-ul (fără să instalezi nimic pe calculator)
1. Fă-ți un cont gratuit pe github.com.
2. Creează un repository nou, apoi apasă *uploading an existing file* și trage în pagină **tot conținutul** acestui folder (inclusiv folderul `.github`).
3. Mergi la tab-ul **Actions**. Build-ul pornește singur și durează câteva minute.
4. Când build-ul e gata, APK-ul apare la **Releases**: github.com/Bubulul/pret-alert/releases/latest/download/PretAlert.apk

## Instalare pe Motorola
1. Copiază `app-debug.apk` pe telefon (sau descarcă-l direct de pe telefon).
2. Deschide fișierul. Telefonul îți cere să permiți instalarea din această sursă: apasă *Setări → Permite*.
3. Deschide Preț Alert și permite notificările.
4. **Important pe Motorola:** Setări → Aplicații → Preț Alert → Baterie → *Fără restricții*. Altfel telefonul poate opri verificările din fundal.

## Alternativ: Android Studio
Deschide folderul în Android Studio și apasă *Run*.
