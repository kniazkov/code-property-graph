#include <fstream>

int main() {
    std::filebuf fb;
    std::streampos p = fb.pubseekpos(std::streampos(0), std::ios_base::in);
    return (p == std::streampos(std::streamoff(-1))) ? 0 : 1;
}
