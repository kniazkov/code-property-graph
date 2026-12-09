#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_filebuf2.txt";
    std::filebuf fb;
    fb.open(name, std::ios_base::out);
    fb.sputc('x');
    fb.close();
    std::remove(name);
    return 0;
}
