#include <fstream>

int main() {
    std::fstream f;
    return (f.rdbuf() != 0) ? 0 : 1;
}
