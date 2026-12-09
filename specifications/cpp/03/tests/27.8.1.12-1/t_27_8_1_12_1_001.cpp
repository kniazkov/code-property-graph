#include <fstream>

int main() {
    std::fstream f;
    return f.is_open() ? 1 : 0;
}
