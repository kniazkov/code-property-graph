#include <fstream>

int main() {
    std::ofstream out;
    return (out.rdbuf() != 0) ? 0 : 1;
}
