#include <fstream>
#include <sstream>

int main() {
    std::ostringstream* os = 0;
    std::ostream* o1 = os;
    std::ofstream* ofs = 0;
    std::ostream* o2 = ofs;
    (void)o1;
    (void)o2;
    return 0;
}
