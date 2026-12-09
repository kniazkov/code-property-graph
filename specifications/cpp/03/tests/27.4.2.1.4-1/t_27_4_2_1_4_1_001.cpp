#include <cstdio>
#include <fstream>

int main() {
    {
        std::ofstream f("t_openmode.txt", std::ios_base::out | std::ios_base::trunc);
        f << "x";
    }
    char c = 0;
    {
        std::ifstream g("t_openmode.txt", std::ios_base::in);
        g >> c;
    }
    std::remove("t_openmode.txt");
    return (c == 'x') ? 0 : 1;
}
