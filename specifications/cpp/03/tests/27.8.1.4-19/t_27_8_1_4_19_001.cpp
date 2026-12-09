#include <cstdio>
#include <fstream>
#include <locale>

int main() {
    const char* name = "t_imbue2.txt";
    std::filebuf fb;
    fb.open(name, std::ios_base::out);
    fb.pubimbue(std::locale::classic());
    fb.sputc('x');
    fb.close();
    std::remove(name);
    return 0;
}
