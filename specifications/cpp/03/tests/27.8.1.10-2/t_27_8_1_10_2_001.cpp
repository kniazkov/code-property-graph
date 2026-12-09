#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_ofo.txt";
    std::ofstream out(name);
    bool before = out.is_open();
    out.close();
    bool after = out.is_open();
    std::remove(name);
    return (before && !after) ? 0 : 1;
}
