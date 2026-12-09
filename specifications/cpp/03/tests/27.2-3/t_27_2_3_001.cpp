#include <fstream>
#include <sstream>

int main() {
    std::stringbuf* sb = 0;
    std::streambuf* b1 = sb;
    std::filebuf* fb = 0;
    std::streambuf* b2 = fb;
    (void)b1;
    (void)b2;
    return 0;
}
