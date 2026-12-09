#include <sstream>

int main() {
    std::ostringstream os;
    return (os.rdstate() == std::ios_base::goodbit) ? 0 : 1;
}
