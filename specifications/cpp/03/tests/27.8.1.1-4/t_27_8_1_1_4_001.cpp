#include <fstream>

int main() {
    std::filebuf fb;
    std::streampos p = fb.pubseekoff(0, std::ios_base::beg, std::ios_base::in);
    (void)p;
    return 0;
}
