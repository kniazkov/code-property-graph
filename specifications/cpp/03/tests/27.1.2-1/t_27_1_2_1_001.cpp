#include <ios>

int main() {
    std::streamoff off = 0;
    std::streampos pos = std::streampos(off);
    return (pos == std::streampos(0)) ? 0 : 1;
}
