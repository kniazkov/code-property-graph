#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_ofcl.txt";
    std::ofstream out(name);
    out << "m";
    out.close();
    bool closed = !out.is_open();
    std::remove(name);
    return closed ? 0 : 1;
}
