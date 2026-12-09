#include <ios>

int main() {
    std::basic_ios<char> io(0);
    return (io.rdstate() & std::ios_base::badbit) ? 0 : 1;
}
