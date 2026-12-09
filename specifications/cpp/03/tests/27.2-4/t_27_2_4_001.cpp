#include <fstream>
#include <sstream>

int main() {
    std::istringstream* is = 0;
    std::istream* i1 = is;
    std::ifstream* ifs = 0;
    std::istream* i2 = ifs;
    (void)i1;
    (void)i2;
    return 0;
}
