#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_fso.txt";
    std::fstream f(name, std::ios_base::out);
    bool before = f.is_open();
    f.close();
    bool after = f.is_open();
    std::remove(name);
    return (before && !after) ? 0 : 1;
}
