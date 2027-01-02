# LiCal 0.2.2

Hier steht alles, was seit 0.1.3 dazugekommen ist.

## Neu
- Android: Du kannst Termine in der Tagesansicht verschieben. Halte den Termin und zieh ihn an die neue Zeit, er rastet alle 15 Minuten ein. Danach kannst du es zehn Sekunden lang mit „Rückgängig“ zurücknehmen.
- Ubuntu: Strg+Z nimmt Änderungen an Terminen und Kalendern zurück, solange LiCal offen ist.
- Wiederholt sich ein Termin, steht jetzt bei seinen Einzelheiten, wie oft, zum Beispiel „Jede Woche am Freitag“. Auf Android tippst du dafür auf den Termin, auf Ubuntu klickst du ihn in der Tagesansicht an.
- Du kannst eine Serie beenden und die vergangenen Termine behalten. Öffne den ersten Termin, der nicht mehr stattfindet, und lösch ihn mit allen zukünftigen.

## Damit nichts verloren geht
- Ist der Speicher voll, sagt LiCal es dir. Lass es dann offen. Sobald wieder Platz ist, sichert es deine Änderungen.
- Ist die Kalenderdatei beschädigt, öffnet LiCal den letzten guten Stand und sagt dir, von wann er ist.
- Android: Lässt sich ein Termin nicht in einen Kalender von Google oder einer anderen App verschieben, geht er nicht verloren.
- Android: Ein halb ausgefüllter Termin ist noch da, wenn du zwischendurch eine andere App benutzt.
- Ubuntu: Gibst du das Passwort für den Schlüsselbund nicht ein, zeigt LiCal keine Termine. Sie sind aber noch da und erscheinen wieder, wenn du ihn entsperrst und LiCal neu öffnest.

## Behoben
- Sicherheit: Eine fehlerhafte oder absichtlich veränderte Kalenderdatei konnte dafür sorgen, dass LiCal keine Termine mehr zeigte. Gelöscht wurden sie nicht. Nach dem Update sind sie wieder zu sehen.
- Serien, die schon viele Jahre laufen, verschwinden nicht mehr aus dem Kalender. Alte Serien, die du nie beendet hast, können deshalb wieder auftauchen.
- Änderst du, wie oft sich ein Termin wiederholt, gilt das ab diesem Termin. Die früheren bleiben stehen. Ein festgelegtes Ende der Serie entfällt dabei.
- Hast du einzelne Tage einer Serie gelöscht, bleiben sie auch gelöscht, wenn du die Serie teilst oder einliest.
- Serien aus anderen Kalendern enden am richtigen Tag.
- Android: Auch bei sehr großer Schrift wird im Kalender kein Tag mehr abgeschnitten.
- Android: Möchte eine andere App einen Tag im Kalender zeigen, kannst du dafür LiCal wählen.
- Uhrzeiten richten sich nach deinem Gerät, mit 12 oder 24 Stunden.
- Viele Texte sind klarer.

## Gut zu wissen
Deine eigenen Kalender liegen nur auf deinem Gerät. Geht es verloren, sind sie weg. Ganze Kalender sichern oder auf ein anderes Gerät mitnehmen kann LiCal noch nicht. Einzelne Termine kannst du als QR-Code weitergeben, auf Ubuntu auch als Datei.

---

# LiCal 0.2.2

This is everything that has changed since 0.1.3.

## New
- Android: You can move events in the day view. Hold the event and drag it to the new time. It snaps to every 15 minutes. For ten seconds afterwards, “Undo” puts it back.
- Ubuntu: Ctrl+Z undoes changes to events and calendars while LiCal is open.
- If an event repeats, its details now say how often, for example “Every week on Friday”. On Android, tap the event. On Ubuntu, click it in the day view.
- You can end a series and keep the past events. Open the first event that is no longer taking place and delete it together with all future ones.

## So that nothing gets lost
- If your storage is full, LiCal tells you. Keep it open, and it saves your changes as soon as there is space again.
- If the calendar file is damaged, LiCal opens the last good version and tells you when it was saved.
- Android: If an event can’t be moved to a calendar from Google or another app, it isn’t lost.
- Android: A half-finished event is still there if you use another app in between.
- Ubuntu: If you don’t enter the password for the keyring, LiCal shows no events. They are still there and come back once you unlock the keyring and reopen LiCal.

## Fixed
- Security: A faulty or deliberately altered calendar file could stop LiCal from showing any events. They were not deleted. After the update they are visible again.
- Series that have been running for many years no longer disappear from the calendar. Old series that you never ended may therefore show up again.
- If you change how often an event repeats, this applies from that event on. The earlier ones stay. Any end set for the series is removed.
- If you deleted single days of a series, they now stay deleted when you share or import it.
- Series from other calendars end on the right day.
- In English, the day now comes before the month, except in the USA and a few other countries.
- Android: Even with very large text, no day in the calendar is cut off any more.
- Android: When another app wants to show a day in the calendar, you can choose LiCal.
- Times follow your device’s setting, 12 or 24 hours.
- Many texts are clearer.

## Good to know
Your own calendars are stored only on your device. If you lose it, they are gone. LiCal can’t yet back up whole calendars or move them to another device. You can pass on single events as a QR code, on Ubuntu also as a file.

---

# LiCal 0.2.2

Voici tout ce qui a changé depuis la version 0.1.3.

## Nouveautés
- Android : vous pouvez déplacer un événement dans la vue du jour. Maintenez-le et faites-le glisser vers la nouvelle heure, par pas de 15 minutes. Pendant dix secondes, « Annuler » le remet à sa place.
- Ubuntu : Ctrl+Z annule les modifications des événements et des calendriers tant que LiCal est ouvert.
- Si un événement se répète, ses détails indiquent maintenant à quelle fréquence, par exemple « Chaque semaine le vendredi ». Sur Android, touchez l’événement. Sur Ubuntu, cliquez dessus dans la vue du jour.
- Vous pouvez terminer une série et garder les événements passés. Ouvrez le premier événement qui n’a plus lieu et supprimez-le avec tous les événements futurs.

## Pour ne rien perdre
- Si l’espace de stockage est plein, LiCal vous le dit. Laissez-le ouvert : il enregistre vos modifications dès qu’il y a de nouveau de la place.
- Si le fichier du calendrier est endommagé, LiCal ouvre la dernière version intacte et vous indique sa date.
- Android : si un événement ne peut pas être déplacé vers un calendrier de Google ou d’une autre application, il n’est pas perdu.
- Android : un événement à moitié rempli est toujours là si vous utilisez une autre application entre-temps.
- Ubuntu : si vous ne saisissez pas le mot de passe du trousseau, LiCal n’affiche aucun événement. Ils sont toujours là et reviennent quand vous déverrouillez le trousseau et rouvrez LiCal.

## Corrections
- Sécurité : un fichier de calendrier défectueux ou modifié volontairement pouvait empêcher LiCal d’afficher les événements. Ils n’étaient pas supprimés. Après la mise à jour, ils sont de nouveau visibles.
- Les séries qui durent depuis de nombreuses années ne disparaissent plus du calendrier. D’anciennes séries que vous n’avez jamais terminées peuvent donc réapparaître.
- Si vous modifiez la fréquence d’un événement, cela s’applique à partir de celui-ci. Les précédents restent. Si une fin était définie pour la série, elle est supprimée.
- Si vous avez supprimé certains jours d’une série, ils restent supprimés quand vous la partagez ou l’importez.
- Les séries d’autres calendriers se terminent le bon jour.
- Android : même avec de très grands caractères, aucun jour n’est plus coupé dans le calendrier.
- Android : si une autre application veut afficher un jour dans le calendrier, vous pouvez choisir LiCal.
- Les heures suivent le réglage de votre appareil, sur 12 ou 24 heures.
- De nombreux textes sont plus clairs.

## Bon à savoir
Vos propres calendriers se trouvent uniquement sur votre appareil. Si vous le perdez, ils sont perdus aussi. LiCal ne peut pas encore sauvegarder des calendriers entiers ni les transférer vers un autre appareil. Vous pouvez transmettre des événements un par un sous forme de code QR, et aussi sous forme de fichier sur Ubuntu.
