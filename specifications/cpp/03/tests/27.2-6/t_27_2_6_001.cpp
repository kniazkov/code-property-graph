#include <fstream>
#include <sstream>

int main() {
    std::stringstream* ss = 0;
    std::iostream* i1 = ss;
    std::fstream* fs = 0;
    std::iostream* i2 = fs;
    (void)i1;
    (void)i2;
    return 0;
}
