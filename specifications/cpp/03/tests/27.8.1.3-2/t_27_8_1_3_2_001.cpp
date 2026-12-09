#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_open.txt";
    std::filebuf fb;
    std::filebuf* r = fb.open(name, std::ios_base::out);
    bool ok = (r == &fb && fb.is_open());
    fb.close();
    std::remove(name);
    return ok ? 0 : 1;
}
