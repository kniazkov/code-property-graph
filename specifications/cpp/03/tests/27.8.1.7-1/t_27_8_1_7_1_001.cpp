#include <fstream>

int main() {
    std::ifstream in;
    return (in.rdbuf() != 0) ? 0 : 1;
}
