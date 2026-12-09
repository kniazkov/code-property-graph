#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_isopen.txt";
    std::filebuf fb;
    bool before = fb.is_open();
    fb.open(name, std::ios_base::out);
    bool after = fb.is_open();
    fb.close();
    std::remove(name);
    return (!before && after) ? 0 : 1;
}
