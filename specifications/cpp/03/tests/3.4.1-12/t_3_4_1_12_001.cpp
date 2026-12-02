#include <cassert>

struct Config {
    static const int width = 4;
    static int cells[width];
};

int Config::cells[Config::width];

int main() {
    assert(sizeof(Config::cells) / sizeof(int) == 4);
    return 0;
}
