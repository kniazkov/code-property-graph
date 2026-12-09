#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_fsop.txt";
    std::fstream f;
    f.open(name, std::ios_base::out);
    bool ok = f.is_open();
    f << "j";
    f.close();
    std::remove(name);
    return ok ? 0 : 1;
}
