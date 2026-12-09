#include <sstream>

int main() {
    std::stringbuf buf("abcdef");
    buf.pubseekpos(std::streampos(2), std::ios_base::in);
    return (buf.sgetc() == 'c') ? 0 : 1;
}
