#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_ofop.txt";
    std::ofstream out;
    out.open(name);
    bool ok = out.is_open();
    out << "k";
    out.close();
    std::remove(name);
    return ok ? 0 : 1;
}
