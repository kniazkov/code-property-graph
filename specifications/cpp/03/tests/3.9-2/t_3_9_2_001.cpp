#include <cassert>
#include <cstring>

struct Pod {
    int a;
    int b;
};

int main() {
    Pod obj;
    obj.a = 1;
    obj.b = 2;
    char buf[sizeof(Pod)];
    std::memcpy(buf, &obj, sizeof(Pod));
    obj.a = 9;
    obj.b = 9;
    std::memcpy(&obj, buf, sizeof(Pod));
    assert(obj.a == 1 && obj.b == 2);
    return 0;
}
