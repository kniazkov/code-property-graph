#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_ifop.txt";
    {
        std::ofstream o(name);
        o << "z";
    }
    std::ifstream in;
    in.open(name);
    bool ok = in.is_open();
    std::ifstream bad;
    bad.open("no_such_file_abc.txt");
    std::remove(name);
    return (ok && bad.fail()) ? 0 : 1;
}
