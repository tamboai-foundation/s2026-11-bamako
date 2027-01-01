"""F1-17 : protection d'un texte alphabétique par les « moitiés croisées ».

Chaque lettre a un rang : A = 0, B = 1, ... Z = 25.

Protéger :
    - première moitié (A à M, rangs 0 à 12)   : nouveau rang = 25 - 2 x rang
    - deuxième moitié (N à Z, rangs 13 à 25)  : nouveau rang = 2 x (rang - 13)

La première moitié ne donne que des rangs impairs, la deuxième que des rangs
pairs : deux lettres différentes ne donnent donc jamais la même lettre.
"""


def proteger_rang(rang):
    """Transforme le rang (0 à 25) d'une lettre en rang protégé."""
    if rang < 13:
        return 25 - 2 * rang
    return 2 * (rang - 13)


def deproteger_rang(rang):
    """Retrouve le rang d'origine à partir du rang protégé."""
    if rang % 2 == 1:  # impair : la lettre venait de la première moitié
        return (25 - rang) // 2
    return rang // 2 + 13  # pair : elle venait de la deuxième moitié


def _transformer(texte, regle):
    """Applique une règle à chaque lettre de A à Z, en gardant la casse."""
    resultat = []
    for caractere in texte:
        if "A" <= caractere <= "Z":
            resultat.append(chr(regle(ord(caractere) - ord("A")) + ord("A")))
        elif "a" <= caractere <= "z":
            resultat.append(chr(regle(ord(caractere) - ord("a")) + ord("a")))
        else:
            resultat.append(caractere)  # espace, chiffre, accent : inchangé
    return "".join(resultat)


def proteger(texte):
    return _transformer(texte, proteger_rang)


def deproteger(texte):
    return _transformer(texte, deproteger_rang)


if __name__ == "__main__":
    message = input("Votre message : ")
    protege = proteger(message)
    print("Protégé    :", protege)
    print("Déprotégé  :", deproteger(protege))
