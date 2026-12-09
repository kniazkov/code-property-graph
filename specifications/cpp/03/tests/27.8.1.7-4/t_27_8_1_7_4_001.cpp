#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_ifcl.txt";
    {
        std::ofstream o(name);
        o << "q";
    }
    std::ifstream in(name);
    in.close();
    bool closed = !in.is_open();
    std::remove(name);
    return closed ? 0 : 1;
}
