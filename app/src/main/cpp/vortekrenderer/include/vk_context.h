#ifndef VORTEK_CONTEXT_H
#define VORTEK_CONTEXT_H

#include <stdatomic.h>

#include "vortek.h"
#include "xwindow_swapchain.h"
#include "texture_decoder.h"
#include "async_pipeline_manager.h"
#include "synchronization_object_manager.h"

typedef struct VkContext {
    int clientFd;
    int vkMaxVersion;
    short maxDeviceMemory;
    short imageCacheSize;
    ResourceMemoryType resourceMemoryType;
    ArrayList* exposedDeviceExtensions;
    ArrayList* disabledDeviceExtensions;
    uint64_t totalAllocationSize;
    uint8_t presentMode;
    uint16_t maxFramerate;
    bool asyncPipelineCreation;

    bool hasExternalMemoryFd;
    bool hasExternalMemoryDMABuf;

#if ENABLE_VALIDATION_LAYER
    VkDebugReportCallbackEXT debugReportCallback;
#endif

    char* inputBuffer;
    int inputBufferSize;
    MemoryPool memoryPool;

    pthread_t requestHandlerThread;
    /** The request that is being handled, and when this has started in milliseconds, or 0 while there is none. */
    atomic_int currentRequest;
    atomic_llong currentRequestStart;
    RingBuffer* clientRing;
    RingBuffer* serverRing;
    RingBufferPool ringPool[RING_POOL_ARRAY_LEN];
    VkResult status;

    int graphicsQueueIndex;

    TextureDecoder* textureDecoder;
    ShaderInspector* shaderInspector;
    ThreadPool* threadPool;

    ArrayList extraDataRequests;
    pthread_mutex_t extraDataRequestsMutex;

    /** The threads of the pool use the queues of the device too, but only one thread may do so at a time. */
    pthread_mutex_t queueMutex;

    JMethods jmethods;
    uint8_t engineID;
    uint32_t engineVersion;
    VkDriverId driverID;

    AsyncPipelineManager asyncPipelineManager;
} VkContext;

typedef struct ExtraDataRequest {
    uint16_t requestId;
    void* data;
    int size;
} ExtraDataRequest;

extern VkContext* createVkContext(JNIEnv *env, jobject obj, int clientFd, jobject options);
extern void destroyVkContext(JNIEnv *env, VkContext* context);
extern bool handleExtraDataRequest(VkContext* context, uint16_t requestId, int requestLength);
extern void describeCurrentRequests(char* buffer, int size);

#endif
