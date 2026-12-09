#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_overflow.txt";
    std::filebuf fb;
    fb.open(name, std::ios_base::out);
    fb.sputc('x');
    fb.close();
    std::ifstream i(name);
    char c = 0;
    i >> c;
    std::remove(name);
    return (c == 'x') ? 0 : 1;
}
