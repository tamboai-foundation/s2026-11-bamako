# F1-17 : les moitiés croisées

Méthode de protection d'un texte alphabétique. Protéger puis déprotéger redonne exactement le message.

## La règle

Chaque lettre a un rang, de A = 0 à Z = 25.

| Lettre d'origine | Rang protégé | Résultat |
|---|---|---|
| A à M (rangs 0 à 12) | 25 - 2 × rang | toujours impair |
| N à Z (rangs 13 à 25) | 2 × (rang - 13) | toujours pair |

```
Origine : A B C D E F G H I J K L M N O P Q R S T U V W X Y Z
Protégé : Z X V T R P N L J H F D B A C E G I K M O Q S U W Y
```

Exemple : `BAMAKO` devient `XZBZFC`.

## Revenir au message

- Rang impair : rang d'origine = (25 - rang) / 2
- Rang pair : rang d'origine = rang / 2 + 13

## Pourquoi la règle d'or est respectée

La première moitié ne donne que des rangs impairs et la deuxième que des rangs pairs : elles ne peuvent pas se croiser. Dans une même moitié, deux rangs différents donnent deux résultats différents. Chaque lettre protégée vient donc d'une seule lettre.

## Limites

- Une lettre est toujours remplacée par la même lettre : l'analyse des fréquences permet de casser la méthode sur un texte assez long.
- Il n'y a pas de clé : qui connaît la méthode peut lire tous les messages.
- Les espaces, chiffres, accents et signes de ponctuation ne sont pas protégés.

## Lancer

```
python moities_croisees.py
python -m unittest -v
```
