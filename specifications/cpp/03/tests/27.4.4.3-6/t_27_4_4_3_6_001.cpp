#include <sstream>

int main() {
    std::ostringstream os;
    os.setstate(std::ios_base::eofbit);
    return (os.rdstate() & std::ios_base::eofbit) ? 0 : 1;
}
