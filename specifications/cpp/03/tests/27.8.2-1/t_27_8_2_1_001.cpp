#include <cstdio>

int main() {
    const char* name = "t_stdio.txt";
    FILE* f = std::fopen(name, "w");
    if (!f) return 1;
    std::fputs("ok", f);
    std::fclose(f);
    f = std::fopen(name, "r");
    if (!f) return 1;
    char buf[8] = {0};
    std::fgets(buf, sizeof buf, f);
    std::fclose(f);
    std::remove(name);
    return (buf[0] == 'o' && buf[1] == 'k') ? 0 : 1;
}
