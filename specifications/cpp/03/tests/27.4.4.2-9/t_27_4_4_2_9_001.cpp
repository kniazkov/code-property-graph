#include <locale>
#include <sstream>

int main() {
    std::ostringstream os;
    std::locale old = os.getloc();
    std::locale ret = os.imbue(std::locale::classic());
    return (ret == old) ? 0 : 1;
}
