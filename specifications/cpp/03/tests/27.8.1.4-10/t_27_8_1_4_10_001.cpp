#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_setbuf.txt";
    std::filebuf fb;
    fb.open(name, std::ios_base::out);
    fb.pubsetbuf(0, 0);
    fb.sputc('x');
    fb.close();
    std::remove(name);
    return 0;
}
