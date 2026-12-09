#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_filebuf1.txt";
    std::filebuf fb;
    fb.open(name, std::ios_base::out);
    bool ok = fb.is_open();
    fb.close();
    std::remove(name);
    return ok ? 0 : 1;
}
