#include <fstream>

int main() {
    std::ifstream in;
    return in.is_open() ? 1 : 0;
}
