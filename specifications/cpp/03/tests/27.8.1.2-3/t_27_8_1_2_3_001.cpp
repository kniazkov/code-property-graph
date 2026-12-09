#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_filebuf_dtor.txt";
    {
        std::filebuf fb;
        fb.open(name, std::ios_base::out);
        fb.sputc('x');
    }
    int r = std::remove(name);
    return (r == 0) ? 0 : 1;
}
