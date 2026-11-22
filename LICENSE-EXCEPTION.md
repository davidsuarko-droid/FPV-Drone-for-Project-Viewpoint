# Исключение на связывание

Этот мод под GPL-3.0-or-later (`LICENSE`). К ней добавлено исключение, текст которого ниже.
Оно нужно по простой причине: мод по устройству **не может** работать отдельно от закрытого
кода. Его jar загружается в ту же виртуальную машину, что и игра, зовёт классы `zombie.*`,
грузится патчером ZombieBuddy и обращается к API Project Viewpoint. Без исключения тот, кто
захочет раздавать производное, обязан по строгому чтению GPL предоставить исходники всей
объединённой работы — то есть и самой игры, чего он сделать не может.

Исключение снимает именно эту невозможность и ничего больше. Производное от нашего кода
по-прежнему обязано быть открытым.

---

## Текст исключения

> Дополнительное разрешение по статье 7 GNU GPL версии 3.
>
> В дополнение к правам, предоставленным GNU General Public License версии 3, правообладатели
> настоящей программы разрешают связывать её, объединять и распространять в объединённом виде с
> программой Project Zomboid, её средой выполнения и теми программами, которые необходимы для
> её загрузки в эту среду, — а именно с загрузчиком ZombieBuddy и с Project Viewpoint, —
> несмотря на то, что перечисленные программы распространяются на несовместимых с GNU GPL
> условиях, и не требуют предоставления исходного кода этих программ.
>
> Это разрешение распространяется только на перечисленные программы и на то, что необходимо
> для запуска настоящей программы внутри Project Zomboid. Оно не разрешает распространять в
> закрытом виде настоящую программу или произведения, производные от неё.
>
> Если вы изменяете настоящую программу, вы вправе распространить своё изменение без этого
> разрешения — но не обязаны: разрешение сохраняется в изменённой версии, если вы его не
> удалили.

---

## English

> Additional permission under GNU GPL version 3 section 7.
>
> In addition to the permissions granted by the GNU General Public License version 3, the
> copyright holders of this program give you permission to link, combine and distribute this
> program in combination with Project Zomboid, its runtime, and the programs required to load
> this program into that runtime — namely the ZombieBuddy loader and Project Viewpoint — even
> though those programs are distributed under terms incompatible with the GNU GPL, and without
> any obligation to provide the source code of those programs.
>
> This permission covers only the programs named above and whatever is required to run this
> program inside Project Zomboid. It does not permit distributing this program, or works
> derived from it, in closed form.
>
> If you modify this program, you may remove this additional permission from your version; you
> are not required to, and it survives in a modified version unless you remove it.

---

## Чего исключение **не** делает

- Не разрешает закрыть производное от нашего кода. Форк мода остаётся открытым.
- Не распространяется на чужие дополнения. Дополнение, обращающееся к нашему коду, остаётся
  под действием GPL, то есть должно быть открытым. Это решено осознанно, а не упущено:
  см. `CONTRIBUTING.md`, раздел про дополнения.
