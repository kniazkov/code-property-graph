#include <cassert>
#include <cstdio>

int main() {
    FILE* file = std::tmpfile();
    assert(file != 0);
    std::fputs("data", file);
    std::fclose(file);
    return 0;
}
