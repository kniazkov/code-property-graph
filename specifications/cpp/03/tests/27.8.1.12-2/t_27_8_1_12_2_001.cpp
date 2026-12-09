#include <cstdio>
#include <fstream>
#include <string>

int main() {
    const char* name = "t_fsc.txt";
    {
        std::ofstream o(name);
        o << "ab";
    }
    std::fstream f(name, std::ios_base::in | std::ios_base::out);
    std::string s;
    f >> s;
    std::remove(name);
    return (s == "ab") ? 0 : 1;
}
