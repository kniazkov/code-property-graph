#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_ifo.txt";
    {
        std::ofstream o(name);
        o << "x";
    }
    std::ifstream in(name);
    bool before = in.is_open();
    in.close();
    bool after = in.is_open();
    std::remove(name);
    return (before && !after) ? 0 : 1;
}
