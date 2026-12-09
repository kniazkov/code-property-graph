#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_closeopen.txt";
    std::filebuf fb;
    fb.open(name, std::ios_base::out);
    fb.close();
    bool ok = !fb.is_open();
    std::remove(name);
    return ok ? 0 : 1;
}
