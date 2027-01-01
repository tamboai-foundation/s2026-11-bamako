import random
import string
import unittest

from moities_croisees import deproteger, proteger


class TestMoitiesCroisees(unittest.TestCase):
    def test_exemple_calcule_a_la_main(self):
        self.assertEqual(proteger("BAMAKO"), "XZBZFC")
        self.assertEqual(deproteger("XZBZFC"), "BAMAKO")

    def test_regle_d_or(self):
        """26 lettres différentes donnent 26 lettres différentes."""
        alphabet = string.ascii_uppercase
        self.assertEqual(sorted(proteger(alphabet)), list(alphabet))

    def test_aucune_lettre_ne_reste_identique(self):
        for lettre in string.ascii_letters:
            self.assertNotEqual(proteger(lettre), lettre)

    def test_aller_retour_sur_1000_textes_au_hasard(self):
        hasard = random.Random(17)
        for _ in range(1000):
            longueur = hasard.randint(0, 100)
            texte = "".join(hasard.choices(string.ascii_letters + " ", k=longueur))
            self.assertEqual(deproteger(proteger(texte)), texte)

    def test_majuscules_et_minuscules_conservees(self):
        self.assertEqual(proteger("Bamako"), "Xzbzfc")

    def test_autres_caracteres_inchanges(self):
        self.assertEqual(proteger("12, é !"), "12, é !")

    def test_texte_vide(self):
        self.assertEqual(proteger(""), "")


if __name__ == "__main__":
    unittest.main()
