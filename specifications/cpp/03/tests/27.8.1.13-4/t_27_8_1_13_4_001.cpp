#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_fscl.txt";
    std::fstream f(name, std::ios_base::out);
    f << "n";
    f.close();
    bool closed = !f.is_open();
    std::remove(name);
    return closed ? 0 : 1;
}
