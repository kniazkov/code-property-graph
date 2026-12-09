#include <cstdio>
#include <fstream>
#include <locale>

int main() {
    const char* name = "t_imbue.txt";
    std::filebuf fb;
    fb.open(name, std::ios_base::out);
    fb.pubimbue(std::locale::classic());
    fb.close();
    std::remove(name);
    return 0;
}
