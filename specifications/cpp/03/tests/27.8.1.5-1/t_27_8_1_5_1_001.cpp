#include <cstdio>
#include <fstream>
#include <string>

int main() {
    const char* name = "t_ifstream.txt";
    {
        std::ofstream o(name);
        o << "abc";
    }
    std::ifstream i(name);
    std::string s;
    i >> s;
    std::remove(name);
    return (s == "abc") ? 0 : 1;
}
