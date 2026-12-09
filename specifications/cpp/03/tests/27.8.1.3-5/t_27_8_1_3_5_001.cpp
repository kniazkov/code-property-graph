#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_openret.txt";
    std::filebuf fb;
    std::filebuf* r = fb.open(name, std::ios_base::out);
    bool ok = (r == &fb);
    fb.close();
    std::remove(name);
    return ok ? 0 : 1;
}
