#include <ostream>

int main() {
    std::ostream os(0);
    return (os.rdstate() & std::ios_base::badbit) ? 0 : 1;
}
