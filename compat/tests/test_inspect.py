import importlib.util
from pathlib import Path
import os
import subprocess
import tempfile
import unittest

MODULE = Path(__file__).resolve().parents[1] / 'binary_inventory.py'
spec = importlib.util.spec_from_file_location('desktop_inspect', MODULE)
inspect = importlib.util.module_from_spec(spec)
spec.loader.exec_module(inspect)


class InventoryTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.llvm = Path(os.environ['LLVM_BIN'])

    def run_tool(self, tool, *args):
        subprocess.run([str(self.llvm / tool), *map(str, args)], check=True, capture_output=True)

    def test_original_macho_fixture(self):
        src = self.root / 'fixture.c'
        src.write_text('int main(void) { return 42; }\n')
        obj, binary = self.root / 'fixture.o', self.root / 'fixture-mac'
        self.run_tool('clang', '-target', 'arm64-apple-macos13', '-c', src, '-o', obj)
        lib_src, lib_obj, lib = self.root / 'lib.c', self.root / 'lib.o', self.root / 'libFixture.dylib'
        lib_src.write_text('int fixture(void) { return 42; }\n')
        self.run_tool('clang', '-target', 'arm64-apple-macos13', '-c', lib_src, '-o', lib_obj)
        self.run_tool('ld64.lld', '-dylib', '-arch', 'arm64', '-platform_version', 'macos', '13.0', '13.0', '-install_name', '@rpath/libFixture.dylib', '-o', lib, lib_obj)
        self.run_tool('ld64.lld', '-arch', 'arm64', '-platform_version', 'macos', '13.0', '13.0', '-e', '_main', '-o', binary, obj, lib)
        before = binary.read_bytes()
        row, = inspect.inventory(binary, self.llvm)
        self.assertEqual(row['format'], 'Mach-O candidate')
        self.assertIn('ARM64', row['loader_details']['output'])
        self.assertIn('LC_BUILD_VERSION', row['loader_details']['output'])
        self.assertIn('@rpath/libFixture.dylib', row['loader_details']['output'])
        self.assertEqual(binary.read_bytes(), before)

    def test_original_pe_fixture(self):
        src = self.root / 'fixture.c'
        src.write_text('__declspec(dllimport) int fixture(void); void mainCRTStartup(void) { fixture(); }\n')
        obj, binary = self.root / 'fixture.obj', self.root / 'fixture.exe'
        self.run_tool('clang', '-target', 'x86_64-pc-windows-msvc', '-c', src, '-o', obj)
        lib_src, lib_obj, dll, imp = self.root / 'lib.c', self.root / 'lib.obj', self.root / 'Fixture.dll', self.root / 'Fixture.lib'
        lib_src.write_text('__declspec(dllexport) int fixture(void) { return 42; }\n')
        self.run_tool('clang', '-target', 'x86_64-pc-windows-msvc', '-c', lib_src, '-o', lib_obj)
        self.run_tool('lld-link', '/dll', '/noentry', '/nodefaultlib', f'/out:{dll}', f'/implib:{imp}', lib_obj)
        self.run_tool('lld-link', '/entry:mainCRTStartup', '/subsystem:console', '/nodefaultlib', f'/out:{binary}', obj, imp)
        row, = inspect.inventory(binary, self.llvm)
        self.assertEqual(row['format'], 'PE')
        self.assertIn('IMAGE_FILE_MACHINE_AMD64', row['loader_details']['output'])
        self.assertIn('Fixture.dll', row['loader_details']['output'])

    def test_ignore_nonexecutables_and_symlinks(self):
        (self.root / 'notes.txt').write_text('Not an executable')
        (self.root / 'outside').symlink_to('/bin/sh')
        self.assertEqual(inspect.inventory(self.root, self.llvm), [])

    def test_mz_without_pe(self):
        path = self.root / 'broken.exe'
        path.write_bytes(b'MZ')
        self.assertIsNone(inspect.classify(path))


if __name__ == '__main__':
    unittest.main()
