#include <fstream>

int main() {
    std::ofstream out;
    return out.is_open() ? 1 : 0;
}
