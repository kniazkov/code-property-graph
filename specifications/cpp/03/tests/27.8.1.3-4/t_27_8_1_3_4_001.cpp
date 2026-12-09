#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_ate2.txt";
    std::filebuf fb;
    bool ok = (fb.open(name, std::ios_base::out | std::ios_base::ate) != 0);
    fb.close();
    std::remove(name);
    return ok ? 0 : 1;
}
