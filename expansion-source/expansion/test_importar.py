import unittest
import urllib.parse
from unittest.mock import patch
from importar import normalize, wikidata_page, wikidata_subclass_page


class Test(unittest.TestCase):
    def test_pending(self):
        x = normalize('anime', 1, 'Example', 'anime')
        self.assertFalse(x['playable'])
        self.assertEqual(x['rights_status'], 'pending')

    def test_ids(self):
        self.assertNotEqual(
            normalize('anime', 1, 'X', 'anime')['id'],
            normalize('rick', 1, 'X', 'animation')['id'])

    def test_import_never_embeds_unlicensed_image(self):
        x = normalize('wikidata', 'Q1', 'Name', 'fictional-character',
                      metadata_license='CC0-1.0')
        self.assertIsNone(x['image_url'])
        self.assertEqual(x['image_license'], 'not-provided')
        self.assertFalse(x['playable'])

    @patch('importar.fetch')
    def test_wikidata_ids_and_license(self, fetch):
        fetch.return_value = {'results': {'bindings': [{
            'item': {'value': 'http://www.wikidata.org/entity/Q42'},
            'itemLabel': {'value': 'Example'},
            'workLabel': {'value': 'Example work'},
        }]}}
        rows = wikidata_page(0, 10, 'es')
        self.assertEqual(rows[0]['source_id'], 'Q42')
        self.assertEqual(rows[0]['metadata_license'], 'CC0-1.0')
        self.assertEqual(rows[0]['franchise'], 'Example work')
        self.assertFalse(rows[0]['playable'])
        query = urllib.parse.parse_qs(
            urllib.parse.urlparse(fetch.call_args.args[0]).query
        )['query'][0]
        self.assertIn('wdt:P279 wd:Q95074', query)
        self.assertIn('?item wdt:P31 ?type', query)

    @patch('importar.fetch')
    def test_subclass_import_uses_source_labels_and_cc0_metadata(self, fetch):
        fetch.return_value = {'results': {'bindings': [{
            'item': {'value': 'http://www.wikidata.org/entity/Q24'},
            'itemLabel': {'value': 'Jack Bauer'},
        }]}}
        row = wikidata_subclass_page(0, 10, 'es')[0]
        self.assertEqual(row['source_id'], 'Q24')
        self.assertEqual(row['name'], 'Jack Bauer')
        self.assertEqual(row['metadata_license'], 'CC0-1.0')
        self.assertFalse(row['playable'])

    @patch('importar.time.sleep')
    @patch('importar.wikidata_page')
    def test_wikidata_import_pages_are_bounded(self, page, _sleep):
        from importar import candidates
        def fake_page(offset, limit, language):
            return [normalize('wikidata', f'Q{offset + i + 1}', f'Name {offset + i + 1}',
                              'fictional-character', metadata_license='CC0-1.0')
                    for i in range(limit)]
        page.side_effect = fake_page
        rows = list(candidates('wikidata', 600))
        self.assertEqual(len(rows), 600)
        self.assertEqual([call.args[1] for call in page.call_args_list], [500, 100])
