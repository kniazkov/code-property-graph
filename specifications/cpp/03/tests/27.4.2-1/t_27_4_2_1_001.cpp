#include <ios>

int main() {
    std::ios_base::fmtflags f = std::ios_base::dec;
    std::ios_base::iostate s = std::ios_base::goodbit;
    std::ios_base::openmode m = std::ios_base::in;
    std::ios_base::seekdir d = std::ios_base::beg;
    (void)f;
    (void)s;
    (void)m;
    (void)d;
    return 0;
}
